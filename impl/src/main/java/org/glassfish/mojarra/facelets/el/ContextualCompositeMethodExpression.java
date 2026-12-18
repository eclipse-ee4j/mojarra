/*
 * Copyright (c) 2021, 2022 Contributors to the Eclipse Foundation.
 * Copyright (c) 1997, 2020 Oracle and/or its affiliates. All rights reserved.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v. 2.0, which is available at
 * http://www.eclipse.org/legal/epl-2.0.
 *
 * This Source Code may also be made available under the following Secondary
 * Licenses when the conditions for such availability set forth in the
 * Eclipse Public License v. 2.0 are satisfied: GNU General Public License,
 * version 2 with the GNU Classpath Exception, which is available at
 * https://www.gnu.org/software/classpath/license.html.
 *
 * SPDX-License-Identifier: EPL-2.0 OR GPL-2.0 WITH Classpath-exception-2.0
 */

package org.glassfish.mojarra.facelets.el;

import java.util.logging.Level;
import java.util.logging.Logger;

import jakarta.el.ELContext;
import jakarta.el.ELException;
import jakarta.el.MethodExpression;
import jakarta.el.MethodInfo;
import jakarta.el.MethodNotFoundException;
import jakarta.el.PropertyNotFoundException;
import jakarta.el.ValueExpression;
import jakarta.faces.component.UIComponent;
import jakarta.faces.context.FacesContext;
import jakarta.faces.event.AbortProcessingException;
import jakarta.faces.event.ComponentSystemEvent;
import jakarta.faces.event.ComponentSystemEventListener;
import jakarta.faces.event.PostAddToViewEvent;
import jakarta.faces.validator.ValidatorException;
import jakarta.faces.view.Location;

import org.glassfish.mojarra.component.CompositeComponentStackManager;
import org.glassfish.mojarra.util.FacesLogger;

/**
 * <p>
 * This specialized <code>MethodExpression</code> enables the evaluation of composite component expressions. Instances of this expression will be created when
 * {@link org.glassfish.mojarra.facelets.tag.TagAttributeImpl#getValueExpression(jakarta.faces.view.facelets.FaceletContext, Class)} is invoked and the
 * expression represents a composite component expression (i.e. #{cc.[properties]}).
 * </p>
 *
 * <p>
 * It's important to note that these <code>MethodExpression</code>s are context sensitive in that they leverage the location in which they were referenced in
 * order to push the proper composite component to the evaluation context prior to evaluating the expression itself.
 * </p>
 *
 * Here's an example:
 *
 * <pre>
 * Using Page test.xhtml
 * ---------------------------------
 *    &lt;ez:comp1 do="#{bean.action}" /&gt;
 *
 *
 * comp1.xhtml
 * ---------------------------------
 * &lt;composite:interface&gt;
 *    &lt;composite:attribute name="do" method-signature="String f()" required="true" /&gt;
 * &lt;/composite:interface&gt;
 * &lt;composite:implementation&gt;
 *    &lt;ez:nesting&gt;
 *       &lt;h:commandButton value="Click Me!" action="#{cc.attrs.do} /&gt;
 *    &lt;/ez:nesting&gt;
 * &lt;/composite:implementation&gt;
 *
 * nesting.xhtml
 * ---------------------------------
 * &lt;composite:interface /&gt;
 * &lt;composite:implementation&gt;
 *    &lt;composite:insertChildren&gt;
 * &lt;/composite:implementation&gt;
 * </pre>
 *
 * When <code>commandButton</code> is clicked, the <code>ContextualCompositeMethodExpression</code> first is looked up by
 * {@link org.glassfish.mojarra.facelets.tag.TagAttributeImpl.AttributeLookupMethodExpression} which results an instance of
 * <code>ContextualCompositeMethodExpression</code>. When this <code>ContextualCompositeMethodExpression</code> is invoked, the
 * {@link jakarta.faces.view.Location} object necessary to find the proper composite component will be derived from source <code>ValueExpression</code> provided
 * at construction time.
 *
 * Using the derived {@link jakarta.faces.view.Location}, we can find the composite component that matches 'owns' the template in which the expression was
 * defined in by comparing the path of the Location with the name and library of the {@link jakarta.faces.application.Resource} instance associated with each
 * composite component. If a matching composite component is found, it will be made available to the EL by calling
 * {@link CompositeComponentStackManager#push(jakarta.faces.component.UIComponent)}.
 */
public class ContextualCompositeMethodExpression extends MethodExpression {

    private static final long serialVersionUID = -6281398928485392830L;

    // Log instance for this class
    private static final Logger LOGGER = FacesLogger.FACELETS_EL.getLogger();
    private static final String INVOKE_ERROR = "faces.facelets.el.method.expression.invoke.error: {0} {1}";

    private final MethodExpression delegate;
    private final ValueExpression source;
    private final Location location;
    private String ccClientId;

    // -------------------------------------------------------- Constructors

    public ContextualCompositeMethodExpression(ValueExpression source, MethodExpression delegate) {
        this.delegate = delegate;
        this.source = source;
        location = null;
        FacesContext ctx = FacesContext.getCurrentInstance();
        UIComponent cc = UIComponent.getCurrentCompositeComponent(ctx);
        cc.subscribeToEvent(PostAddToViewEvent.class, new SetClientIdListener(this));
    }

    public ContextualCompositeMethodExpression(Location location, MethodExpression delegate) {
        this.delegate = delegate;
        this.location = location;
        source = null;
        FacesContext ctx = FacesContext.getCurrentInstance();
        UIComponent cc = UIComponent.getCurrentCompositeComponent(ctx);
        cc.subscribeToEvent(PostAddToViewEvent.class, new SetClientIdListener(this));
    }

    // ------------------------------------------- Methods from MethodExpression

    @Override
    public MethodInfo getMethodInfo(ELContext elContext) {
        return delegate.getMethodInfo(elContext);
    }

    @Override
    public Object invoke(ELContext elContext, Object[] objects) {
        FacesContext ctx = (FacesContext) elContext.getContext(FacesContext.class);
        try {
            boolean pushed = pushCompositeComponent(ctx);
            try {
                return delegate.invoke(elContext, objects);
            }
            finally {
                if (pushed) {
                    popCompositeComponent(ctx);
                }
            }
        }
        catch (ELException ele) {
            rethrowValidatorException(ele);

            if (source != null && ele instanceof MethodNotFoundException) {
                return invokeOuterCompositeMethodExpression(elContext, source, objects, (MethodNotFoundException) ele);
            }

            throw ele;
        }

    }

    /**
     * Invokes the method expression which the source expression evaluates to. With nested composite components, that is the method expression at the next
     * highest nesting level. When the source expression does not resolve, does not evaluate to a method expression, or when that method expression finds no
     * method either, the given {@link MethodNotFoundException} is thrown, so that the caller can try another variant of the method. Any other exception of
     * evaluating the source expression or of the invoked method propagates.
     */
    static Object invokeOuterCompositeMethodExpression(ELContext elContext, ValueExpression source, Object[] params, MethodNotFoundException notFound) {
        Object outer;

        try {
            outer = source.getValue(elContext);
        }
        catch (PropertyNotFoundException e) {
            logInvokeError(Level.FINE, notFound, e, source);
            throw notFound;
        }
        catch (ELException e) {
            rethrowValidatorException(e);
            logInvokeError(Level.WARNING, notFound, e, source);
            throw e;
        }

        if (!(outer instanceof MethodExpression)) {
            throw notFound;
        }

        try {
            return ((MethodExpression) outer).invoke(elContext, params);
        }
        catch (MethodNotFoundException e) {
            throw notFound;
        }
        catch (ELException e) {
            rethrowValidatorException(e);
            logInvokeError(Level.WARNING, notFound, e, source);
            throw e;
        }
    }

    private static void logInvokeError(Level level, MethodNotFoundException notFound, ELException e, ValueExpression source) {
        if (LOGGER.isLoggable(level)) {
            LOGGER.log(level, notFound.toString());
            LOGGER.log(level, INVOKE_ERROR, new Object[] { e.toString(), source.getExpressionString() });
        }
    }

    private static void rethrowValidatorException(ELException e) {
        if (e.getCause() instanceof ValidatorException) {
            throw (ValidatorException) e.getCause();
        }
    }

    // ------------------------------------------------- Methods from Expression

    @Override
    public String getExpressionString() {
        return delegate.getExpressionString();
    }

    @Override
    public boolean equals(Object o) {
        return delegate.equals(o);
    }

    @Override
    public int hashCode() {
        return delegate.hashCode();
    }

    @Override
    public boolean isLiteralText() {
        return delegate.isLiteralText();
    }

    // ----------------------------------------------------- Private Methods

    private boolean pushCompositeComponent(FacesContext ctx) {

        CompositeComponentStackManager manager = CompositeComponentStackManager.getManager(ctx);
        UIComponent foundCc = null;

        if (location != null) {
            foundCc = manager.findCompositeComponentUsingLocation(ctx, location);
        }
        else {
            // We need to obtain the Location of the source expression in order
            // to find the composite component that needs to be available within
            // the evaluation stack.
            if (source instanceof TagValueExpression) {
                ValueExpression orig = ((TagValueExpression) source).getWrapped();
                if (orig instanceof ContextualCompositeValueExpression) {
                    foundCc = manager.findCompositeComponentUsingLocation(ctx, ((ContextualCompositeValueExpression) orig).getLocation());
                }
            }
        }
        if (null == foundCc) {
            foundCc = ctx.getViewRoot().findComponent(ccClientId);
        }

        return manager.push(foundCc);
    }

    private void popCompositeComponent(FacesContext ctx) {

        CompositeComponentStackManager manager = CompositeComponentStackManager.getManager(ctx);
        manager.pop();

    }

    private class SetClientIdListener implements ComponentSystemEventListener {

        private final ContextualCompositeMethodExpression ccME;

        public SetClientIdListener(ContextualCompositeMethodExpression ccME) {
            this.ccME = ccME;
        }

        @Override
        public void processEvent(ComponentSystemEvent event) throws AbortProcessingException {
            ccME.ccClientId = event.getComponent().getClientId();
            event.getComponent().unsubscribeFromEvent(PostAddToViewEvent.class, this);
        }

    }

}

/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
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

package org.glassfish.mojarra.facelets.tag.jstl.core;

import java.io.IOException;
import java.io.StringWriter;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Supplier;

import jakarta.el.ELContext;
import jakarta.el.ELResolver;
import jakarta.el.PropertyNotFoundException;
import jakarta.el.ValueExpression;
import jakarta.faces.component.UIComponent;
import jakarta.faces.context.FacesContext;
import jakarta.faces.view.facelets.FaceletContext;
import jakarta.faces.view.facelets.TagAttribute;
import jakarta.faces.view.facelets.TagConfig;
import jakarta.faces.view.facelets.TagException;
import jakarta.faces.view.facelets.TextHandler;

import org.glassfish.mojarra.facelets.compiler.AbstractUIHandler;
import org.glassfish.mojarra.facelets.el.ELText;
import org.glassfish.mojarra.facelets.tag.TagHandlerImpl;
import org.glassfish.mojarra.util.Util;

/**
 * Simplified implementation of c:set
 *
 * @author Jacob Hookom
 */
public class SetHandler extends TagHandlerImpl {

    private final TagAttribute var;

    private final TagAttribute value;

    private final TagAttribute target;

    private final TagAttribute property;

    private final TagAttribute scope;

    public SetHandler(TagConfig config) {
        super(config);
        value = getAttribute("value");
        var = getAttribute("var");
        target = getAttribute("target");
        property = getAttribute("property");
        scope = getAttribute("scope");

    }

    @Override
    public void apply(FaceletContext ctx, UIComponent parent) throws IOException {

        List<ELText> body = new ArrayList<>();
        boolean bodyHasExpressions = false;
        boolean bodyReproducible = true;

        Iterator<TextHandler> iter = TagHandlerImpl.findNextByType(nextHandler, TextHandler.class);
        while (iter.hasNext()) {
            TextHandler text = iter.next();

            if (text instanceof AbstractUIHandler) {
                ELText bound = ((AbstractUIHandler) text).getELText().apply(ctx.getExpressionFactory(), ctx);
                body.add(bound);
                bodyHasExpressions |= !bound.isLiteral();
            }
            else {
                body.add(new ELText(text.getText(ctx)));
                bodyReproducible &= ELText.isLiteral(text.getText());
            }
        }

        String bodyValue = evaluate(body, ctx);

        // true if either a value in body or value attr
        boolean valSet = !bodyValue.isEmpty() || value != null && value.getValue().length() > 0;

        // Apply precedence algorithm for attributes. The JstlCoreTLV doesn't
        // seem to enforce much in the way of this, so I edburns needs to check
        // with an authority on the matter, probabyl Kin-Man Chung

        ValueExpression veObj;

        if (value != null) {
            veObj = value.getValueExpression(ctx, Object.class);
        }
        else {
            veObj = ctx.getExpressionFactory().createValueExpression(bodyValue, Object.class);

            if (!bodyReproducible) {
                markUnreproducibleBuild(ctx);
            }
            else if (bodyHasExpressions) {
                FacesContext facesContext = ctx.getFacesContext();
                recordBuildTimeDecision(ctx, () -> evaluate(body, facesContext.getELContext()), bodyValue);
            }
        }

        // Otherwise, if var is set, ignore the other attributes
        if (var != null) {
            String scopeStr, varStr = var.getValue(ctx);

            // If scope is set, check for validity
            if (null != scope) {
                if (0 == scope.getValue().length()) {
                    throw new TagException(tag, "zero length scope attribute set");
                }

                if (scope.isLiteral()) {
                    scopeStr = scope.getValue();
                }
                else {
                    scopeStr = scope.getValue(ctx);
                }
                if (scopeStr.equals("page")) {
                    throw new TagException(tag, "page scope does not exist in Faces, consider using view scope instead.");
                }
                if (scopeStr.equals("request") || scopeStr.equals("session") || scopeStr.equals("application") || scopeStr.equals("view")) {
                    scopeStr = scopeStr + "Scope";
                }
                else if (!isScopeName(scopeStr)) {
                    throw new TagException(tag, "scope attribute must be the name of a scope");
                }
                ValueExpression scopeExpression = ctx.getExpressionFactory().createValueExpression(ctx, "#{" + scopeStr + "}", Object.class);
                Object scopeObject = scopeExpression.getValue(ctx);
                if (scopeObject == null) {
                    throw new PropertyNotFoundException("Target Unreachable, [" + scopeStr + "] returned null");
                }
                Object scopedValue = veObj.getValue(ctx);
                ELContext elContext = ctx.getFacesContext().getELContext();
                ELResolver resolver = elContext.getELResolver();
                Object storedValue = convertToPropertyType(ctx, resolver, scopeObject, varStr, scopedValue);
                resolver.setValue(ctx, scopeObject, varStr, storedValue);
                recordBuildTimeDecision(ctx, var);
                recordBuildTimeDecision(ctx, scope);
                recordWrite(ctx, veObj, scopedValue, () -> getValue(elContext, resolver, scopeExpression, varStr), storedValue);
            }
            else {
                // The variable is mapped to the expression itself, so what this build produced does not depend on its
                // value at all; only on the name under which the rest of the build captured it.
                recordBuildTimeDecision(ctx, var);
                ctx.getVariableMapper().setVariable(varStr, veObj);
            }
        }
        else {

            // Otherwise, target, property and value must be set
            if (
                null == target || null == target.getValue() || target.getValue().length() <= 0
                    || null == property || null == property.getValue() || property.getValue().length() <= 0 || !valSet
            ) {

                throw new TagException(tag, "when using this tag either one of var and value, or (target, property, value) must be set.");
            }
            // Ensure that target is an expression
            if (target.isLiteral()) {
                throw new TagException(tag, "value of target attribute must be an expression");
            }
            // Get the value of property
            String propertyStr = null;
            if (property.isLiteral()) {
                propertyStr = property.getValue();
            }
            else {
                propertyStr = property.getValue(ctx);
            }
            ValueExpression targetVe = target.getValueExpression(ctx, Object.class);
            Object targetValue = targetVe.getValue(ctx);
            Object propertyValue = veObj.getValue(ctx);
            ctx.getFacesContext().getELContext().getELResolver().setValue(ctx, targetValue, propertyStr, propertyValue);

            ELContext elContext = ctx.getFacesContext().getELContext();
            String resolvedProperty = propertyStr;
            recordBuildTimeDecision(ctx, property);
            recordBuildTimeDecision(ctx, veObj, propertyValue);
            recordBuildTimeDecision(ctx, targetVe, targetValue);
            recordBuildTimeDecision(ctx, () -> elContext.getELResolver().getValue(elContext, targetValue, resolvedProperty), propertyValue);
        }
    }

    /**
     * Records the write this build performed: the value it wrote, and that value still being the one at the location it wrote it to. The second is what a write
     * the application performed after this build breaks, which re-applying would put back.
     */
    private static void recordWrite(FaceletContext ctx, ValueExpression valueExpression, Object value, Supplier<?> location, Object storedValue) {
        recordBuildTimeDecision(ctx, valueExpression, value);
        recordBuildTimeDecision(ctx, location, storedValue);
    }

    private static Object convertToPropertyType(ELContext context, ELResolver resolver, Object base, String property, Object value) {
        context.setPropertyResolved(false);
        Class<?> type = resolver.getType(context, base, property);
        return context.isPropertyResolved() && type != null ? context.convertToType(value, type) : value;
    }

    private static Object getValue(ELContext context, ELResolver resolver, ValueExpression baseExpression, String property) {
        Object base = baseExpression.getValue(context);
        return base == null ? null : resolver.getValue(context, base, property);
    }

    private static boolean isScopeName(String name) {
        for (String identifier : Util.split(name, '.', -1)) {
            if (!Util.isIdentifier(identifier)) {
                return false;
            }
        }

        return true;
    }

    // Swallow children - if they're text, we've already handled them.
    protected void applyNextHandler(FaceletContext ctx, UIComponent c) {
    }

    private static String evaluate(List<ELText> body, ELContext context) {
        StringWriter writer = new StringWriter();

        try {
            for (ELText text : body) {
                text.write(writer, context);
            }
        }
        catch (IOException e) {
            throw new UncheckedIOException(e);
        }

        return writer.toString();
    }

}

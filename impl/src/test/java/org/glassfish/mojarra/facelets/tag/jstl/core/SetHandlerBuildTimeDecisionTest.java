/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import jakarta.el.StandardELContext;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.context.FacesContext;
import jakarta.faces.view.Location;
import jakarta.faces.view.facelets.FaceletContext;
import jakarta.faces.view.facelets.FaceletHandler;
import jakarta.faces.view.facelets.Tag;
import jakarta.faces.view.facelets.TagAttribute;
import jakarta.faces.view.facelets.TagConfig;
import jakarta.faces.view.facelets.TextHandler;

import org.glassfish.expressly.ExpressionFactoryImpl;
import org.glassfish.mojarra.facelets.compiler.AbstractUIHandler;
import org.glassfish.mojarra.facelets.el.ELText;
import org.glassfish.mojarra.facelets.tag.BuildTimeDecisions;
import org.glassfish.mojarra.facelets.tag.TagAttributeImpl;
import org.glassfish.mojarra.facelets.tag.TagAttributesImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A build in which <code>c:set</code> takes its value from a body with expressions is reproduced by re-applying its facelet only as long as that body still
 * evaluates to the same text. The body expressions keep the variables they were bound to during the build. A body text whose expressions cannot be evaluated
 * again marks the build unreproducible.
 */
class SetHandlerBuildTimeDecisionTest {

    private static final Location LOCATION = new Location("/page.xhtml", 1, 1);

    private final ExpressionFactoryImpl expressionFactory = new ExpressionFactoryImpl();
    private final StandardELContext elContext = new StandardELContext(expressionFactory);
    private final AtomicReference<String> name = new AtomicReference<>("a");
    private final UIViewRoot view = new UIViewRoot();
    private FacesContext facesContext;
    private FaceletContext faceletContext;

    @BeforeEach
    void setUp() {
        facesContext = mock(FacesContext.class);
        when(facesContext.getAttributes()).thenReturn(new HashMap<>());
        when(facesContext.getELContext()).thenReturn(elContext);
        faceletContext = mock(FaceletContext.class, withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        doReturn(facesContext).when(faceletContext).getFacesContext();
        doReturn(expressionFactory).when(faceletContext).getExpressionFactory();
        doReturn(elContext.getELResolver()).when(faceletContext).getELResolver();
        doReturn(elContext.getVariableMapper()).when(faceletContext).getVariableMapper();
        doReturn(elContext.getFunctionMapper()).when(faceletContext).getFunctionMapper();
        elContext.getVariableMapper().setVariable("name", expressionFactory.createValueExpression(name, AtomicReference.class));
    }

    @Test
    void bodyWithExpressionsIsReproducedWhileItEvaluatesToTheSameText() throws Exception {
        applySetWithBody(parsedText("Hello #{name.get()}"));

        assertTrue(BuildTimeDecisions.reproducesBuild(facesContext, view));

        name.set("b");

        assertFalse(BuildTimeDecisions.reproducesBuild(facesContext, view));
    }

    @Test
    void scopedBodyWithExpressionsIsReproducedWhileItEvaluatesToTheSameText() throws Exception {
        elContext.getVariableMapper().setVariable("requestScope", expressionFactory.createValueExpression(new HashMap<>(), Map.class));
        applySetWithBody(parsedText("Hello #{name.get()}"), new TagAttributeImpl(LOCATION, "", "scope", "scope", "request"));

        assertTrue(BuildTimeDecisions.reproducesBuild(facesContext, view));

        name.set("b");

        assertFalse(BuildTimeDecisions.reproducesBuild(facesContext, view));
    }

    @Test
    void bodyKeepsTheVariablesItWasBoundToDuringTheBuild() throws Exception {
        applySetWithBody(parsedText("#{name.get()}"));
        elContext.getVariableMapper().setVariable("name", null);

        assertTrue(BuildTimeDecisions.reproducesBuild(facesContext, view));
    }

    @Test
    void literalBodyIsReproducedWhateverTheExpressionsElsewhereEvaluateTo() throws Exception {
        applySetWithBody(parsedText("Hello"));
        name.set("b");

        assertTrue(BuildTimeDecisions.reproducesBuild(facesContext, view));
    }

    @Test
    void bodyWithExpressionsOfAnotherTextHandlerMarksTheBuildUnreproducible() throws Exception {
        FaceletHandler text = mock(FaceletHandler.class, withSettings().extraInterfaces(TextHandler.class));
        when(((TextHandler) text).getText()).thenReturn("#{name.get()}");
        when(((TextHandler) text).getText(faceletContext)).thenReturn("a");

        applySetWithBody(text);

        assertFalse(BuildTimeDecisions.reproducesBuild(facesContext, view));
    }

    private AbstractUIHandler parsedText(String text) {
        AbstractUIHandler handler = mock(AbstractUIHandler.class);
        when(handler.getELText()).thenReturn(ELText.parse(expressionFactory, elContext, text));
        when(handler.getText()).thenReturn(text);
        return handler;
    }

    private void applySetWithBody(FaceletHandler body, TagAttribute... attributes) throws Exception {
        TagAttribute[] all = new TagAttribute[attributes.length + 1];
        all[0] = new TagAttributeImpl(LOCATION, "", "var", "var", "v");
        System.arraycopy(attributes, 0, all, 1, attributes.length);
        TagConfig config = mock(TagConfig.class);
        when(config.getTag()).thenReturn(new Tag(LOCATION, "jakarta.tags.core", "set", "c:set", new TagAttributesImpl(all)));
        when(config.getNextHandler()).thenReturn(body);
        when(config.getTagId()).thenReturn("j_id1");

        BuildTimeDecisions previous = BuildTimeDecisions.begin(facesContext, view);
        new SetHandler(config).apply(faceletContext, view);
        BuildTimeDecisions.end(facesContext, previous);
    }

}

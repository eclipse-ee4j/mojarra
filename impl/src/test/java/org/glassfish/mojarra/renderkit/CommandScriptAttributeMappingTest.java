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

package org.glassfish.mojarra.renderkit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.util.List;

import jakarta.el.ExpressionFactory;
import jakarta.el.StandardELContext;
import jakarta.faces.application.Application;
import jakarta.faces.component.UIOutput;
import jakarta.faces.component.behavior.AjaxBehavior;
import jakarta.faces.context.FacesContext;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The attributes of a command script reach its ajax behavior as they are: a value expression stays one, and a plain value stays a literal, even when it looks
 * like an expression. Such a value is set programmatically, and evaluating it would run whatever it holds.
 */
class CommandScriptAttributeMappingTest {

    private static final String LOOKS_LIKE_EXPRESSION = "#{'evaluated'}";

    private FacesContext context;

    @BeforeEach
    void setUpCurrentFacesContext() throws Exception {
        ExpressionFactory expressionFactory = ExpressionFactory.newInstance();
        Application application = mock(Application.class);
        when(application.getExpressionFactory()).thenReturn(expressionFactory);

        context = mock(FacesContext.class);
        when(context.getApplication()).thenReturn(application);
        when(context.getELContext()).thenReturn(new StandardELContext(expressionFactory));
        setCurrentInstance(context);
    }

    @AfterEach
    void tearDownCurrentFacesContext() throws Exception {
        setCurrentInstance(null);
    }

    @Test
    void aPlainValueWhichLooksLikeAnExpressionIsNotEvaluated() {
        UIOutput component = new UIOutput();
        component.getAttributes().put("render", LOOKS_LIKE_EXPRESSION);
        component.getAttributes().put("onevent", LOOKS_LIKE_EXPRESSION);
        AjaxBehavior behavior = new AjaxBehavior();

        RenderKitUtils.mapAttributes(context, component, behavior, "render", "onevent");

        assertEquals(List.of(LOOKS_LIKE_EXPRESSION), List.copyOf(behavior.getRender()));
        assertEquals(LOOKS_LIKE_EXPRESSION, behavior.getOnevent());
    }

    @Test
    void aValueExpressionIsEvaluated() {
        UIOutput component = new UIOutput();
        component.setValueExpression(
            "render", context.getApplication().getExpressionFactory()
                .createValueExpression(context.getELContext(), LOOKS_LIKE_EXPRESSION, String.class)
        );
        AjaxBehavior behavior = new AjaxBehavior();

        RenderKitUtils.mapAttributes(context, component, behavior, "render");

        assertEquals(List.of("evaluated"), List.copyOf(behavior.getRender()));
    }

    @Test
    void aPlainBooleanStaysABoolean() {
        UIOutput component = new UIOutput();
        component.getAttributes().put("resetValues", Boolean.TRUE);
        AjaxBehavior behavior = new AjaxBehavior();

        RenderKitUtils.mapAttributes(context, component, behavior, "resetValues");

        assertEquals(Boolean.TRUE, behavior.isResetValues());
    }

    private static void setCurrentInstance(FacesContext facesContext) throws Exception {
        Method setCurrentInstance = FacesContext.class.getDeclaredMethod("setCurrentInstance", FacesContext.class);
        setCurrentInstance.setAccessible(true);
        setCurrentInstance.invoke(null, facesContext);
    }

}

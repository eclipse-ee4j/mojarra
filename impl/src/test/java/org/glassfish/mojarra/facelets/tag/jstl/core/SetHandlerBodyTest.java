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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.util.HashMap;

import jakarta.el.ExpressionFactory;
import jakarta.el.StandardELContext;
import jakarta.el.ValueExpression;
import jakarta.el.VariableMapper;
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
import org.glassfish.mojarra.facelets.tag.TagAttributeImpl;
import org.glassfish.mojarra.facelets.tag.TagAttributesImpl;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * The body of <code>c:set</code> is evaluated once: the text its expressions evaluate to is the value, even when that text looks like an expression itself.
 */
class SetHandlerBodyTest {

    private static final String NS = "jakarta.tags.core";
    private static final Location LOCATION = new Location("/page.xhtml", 1, 1);

    @Test
    void evaluatedBodyIsNotEvaluatedAgain() throws Exception {
        assertEquals("#{7*7}", setVarFromBodyEvaluatingTo("#{7*7}"));
    }

    @Test
    void evaluatedBodyKeepsItsText() throws Exception {
        assertEquals("Hello 49", setVarFromBodyEvaluatingTo("Hello 49"));
    }

    private static Object setVarFromBodyEvaluatingTo(String evaluatedBody) throws Exception {
        ExpressionFactory expressionFactory = new ExpressionFactoryImpl();
        FaceletContext faceletContext = mock(FaceletContext.class);
        VariableMapper variableMapper = mock(VariableMapper.class);
        when(faceletContext.getExpressionFactory()).thenReturn(expressionFactory);
        when(faceletContext.getVariableMapper()).thenReturn(variableMapper);
        FacesContext facesContext = mock(FacesContext.class);
        when(facesContext.getAttributes()).thenReturn(new HashMap<>());
        StandardELContext elContext = new StandardELContext(expressionFactory);
        when(facesContext.getELContext()).thenReturn(elContext);
        when(faceletContext.getFacesContext()).thenReturn(facesContext);

        FaceletHandler body = mock(FaceletHandler.class, withSettings().extraInterfaces(TextHandler.class));
        when(((TextHandler) body).getText()).thenReturn("#{param.x}");
        when(((TextHandler) body).getText(faceletContext)).thenReturn(evaluatedBody);

        TagAttribute var = new TagAttributeImpl(LOCATION, "", "var", "var", "v");
        TagConfig config = mock(TagConfig.class);
        when(config.getTag()).thenReturn(new Tag(LOCATION, NS, "set", "c:set", new TagAttributesImpl(new TagAttribute[] { var })));
        when(config.getNextHandler()).thenReturn(body);
        when(config.getTagId()).thenReturn("j_id1");

        new SetHandler(config).apply(faceletContext, new UIViewRoot());

        ArgumentCaptor<ValueExpression> value = ArgumentCaptor.forClass(ValueExpression.class);
        verify(variableMapper).setVariable(eq("v"), value.capture());
        return value.getValue().getValue(elContext);
    }

}

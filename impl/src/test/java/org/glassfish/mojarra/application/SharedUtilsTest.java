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

package org.glassfish.mojarra.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.faces.application.Application;
import jakarta.faces.context.FacesContext;

import org.junit.jupiter.api.Test;

/**
 * The parameters of a navigation case hold plain values, which go into the redirect URL as they are, apart from expressions, which are evaluated.
 */
class SharedUtilsTest {

    @Test
    void surroundingWhitespaceOfValueIsKept() {
        assertEquals(Map.of("q", List.of(" x ")), SharedUtils.evaluateExpressions(mock(FacesContext.class), Map.of("q", List.of(" x "))));
    }

    @Test
    void expressionIsEvaluated() {
        FacesContext context = mock(FacesContext.class);
        Application application = mock(Application.class);
        when(context.getApplication()).thenReturn(application);
        when(application.evaluateExpressionGet(context, "#{bean.q}", String.class)).thenReturn("x");

        assertEquals(Map.of("q", List.of("x")), SharedUtils.evaluateExpressions(context, Map.of("q", List.of(" #{bean.q} "))));
    }

    @Test
    void valueWhichEvaluatesToNullIsLeftOut() {
        FacesContext context = mock(FacesContext.class);
        when(context.getApplication()).thenReturn(mock(Application.class));

        assertEquals(Map.of("q", List.of("x")), SharedUtils.evaluateExpressions(context, Map.of("q", List.of("#{bean.nothing}", "x"))));
    }

    @Test
    void orderOfParametersIsKept() {
        Map<String, List<String>> parameters = new LinkedHashMap<>();
        parameters.put("z", List.of("1"));
        parameters.put("a", List.of("2"));

        assertEquals(List.of("z", "a"), new ArrayList<>(SharedUtils.evaluateExpressions(mock(FacesContext.class), parameters).keySet()));
    }

}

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

package jakarta.faces.application;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import jakarta.el.ELContext;
import jakarta.el.ExpressionFactory;
import jakarta.el.ValueExpression;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;

/**
 * The parameters of a navigation case hold plain values, which the view handler encodes into the bookmarkable URL. So
 * their expressions are evaluated, and the values are passed on as they are.
 */
class NavigationCaseTest {

    private static final String VIEW_ID = "/b.xhtml";

    private FacesContext context;
    private Application application;
    private ViewHandler viewHandler;

    @BeforeEach
    void setUp() {
        context = mock(FacesContext.class);
        ExternalContext externalContext = mock(ExternalContext.class);
        application = mock(Application.class);
        viewHandler = mock(ViewHandler.class);
        when(context.getExternalContext()).thenReturn(externalContext);
        when(context.getApplication()).thenReturn(application);
        when(application.getViewHandler()).thenReturn(viewHandler);
        ExpressionFactory expressionFactory = mock(ExpressionFactory.class);
        ValueExpression toViewId = mock(ValueExpression.class);
        ELContext elContext = mock(ELContext.class);
        when(application.getExpressionFactory()).thenReturn(expressionFactory);
        when(context.getELContext()).thenReturn(elContext);
        when(expressionFactory.createValueExpression(elContext, VIEW_ID, String.class)).thenReturn(toViewId);
        when(toViewId.getValue(elContext)).thenReturn(VIEW_ID);
        when(externalContext.getRequestScheme()).thenReturn("http");
        when(externalContext.getRequestServerName()).thenReturn("localhost");
        when(externalContext.getRequestServerPort()).thenReturn(8080);
        when(viewHandler.getBookmarkableURL(eq(context), eq(VIEW_ID), any(), anyBoolean())).thenReturn("/app" + VIEW_ID);
    }

    @Test
    void parameterValuesArePassedAsTheyAre() throws Exception {
        assertEquals(Map.of("q", List.of("C++", "50%")), bookmarkableParameters(Map.of("q", List.of("C++", "50%"))));
    }

    @Test
    void parameterValueIsEvaluated() throws Exception {
        when(application.evaluateExpressionGet(context, "#{bean.q}", String.class)).thenReturn("Laurel & Hardy");

        assertEquals(Map.of("q", List.of("Laurel & Hardy")), bookmarkableParameters(Map.of("q", List.of("#{bean.q}"))));
    }

    @Test
    void parameterValueWhichEvaluatesToNullIsLeftOut() throws Exception {
        assertEquals(Map.of("q", List.of("x")), bookmarkableParameters(Map.of("q", List.of("#{bean.nothing}", "x"))));
    }

    @Test
    void surroundingWhitespaceOfValueIsKept() throws Exception {
        assertEquals(Map.of("q", List.of(" x ")), bookmarkableParameters(Map.of("q", List.of(" x "))));
    }

    @Test
    void surroundingWhitespaceOfExpressionIsIgnored() throws Exception {
        when(application.evaluateExpressionGet(context, "#{bean.q}", String.class)).thenReturn("x");

        assertEquals(Map.of("q", List.of("x")), bookmarkableParameters(Map.of("q", List.of(" #{bean.q} "))));
    }

    @Test
    void orderOfParametersIsKept() throws Exception {
        Map<String, List<String>> parameters = new LinkedHashMap<>();
        parameters.put("z", List.of("1"));
        parameters.put("a", List.of("2"));

        assertEquals(List.of("z", "a"), new ArrayList<>(bookmarkableParameters(parameters).keySet()));
    }

    @SuppressWarnings("unchecked")
    private Map<String, List<String>> bookmarkableParameters(Map<String, List<String>> parameters) throws Exception {
        NavigationCase navigationCase = new NavigationCase(null, null, "b", null, VIEW_ID, parameters, false, false);

        assertEquals("http://localhost:8080/app" + VIEW_ID, navigationCase.getBookmarkableURL(context).toString());
        ArgumentCaptor<Map<String, List<String>>> captor = ArgumentCaptor.forClass(Map.class);
        verify(viewHandler).getBookmarkableURL(eq(context), eq(VIEW_ID), captor.capture(), eq(false));
        return captor.getValue();
    }

}

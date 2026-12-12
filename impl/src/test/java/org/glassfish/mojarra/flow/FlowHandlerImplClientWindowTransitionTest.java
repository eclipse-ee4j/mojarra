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

package org.glassfish.mojarra.flow;

import static jakarta.faces.flow.FlowHandler.TO_FLOW_DOCUMENT_ID_REQUEST_PARAM_NAME;
import static org.glassfish.mojarra.flow.FlowHandlerImpl.FLOW_RETURN_DEPTH_PARAM_NAME;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;

import jakarta.faces.application.Application;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A request which names a flow document without a flow id is a flow return. Its return depth is taken over only when it is a number, so that a request without
 * one, or with another value, does not fail.
 */
class FlowHandlerImplClientWindowTransitionTest {

    private final Map<String, String> requestParameters = new HashMap<>();
    private final Map<Object, Object> attributes = new HashMap<>();
    private FacesContext context;
    private FlowHandlerImpl flowHandler;

    @BeforeEach
    void setUp() {
        flowHandler = new FlowHandlerImpl();
        ExternalContext externalContext = mock(ExternalContext.class);
        when(externalContext.getRequestParameterMap()).thenReturn(requestParameters);
        Application application = mock(Application.class);
        when(application.getFlowHandler()).thenReturn(flowHandler);
        UIViewRoot viewRoot = mock(UIViewRoot.class);
        when(viewRoot.getViewId()).thenReturn("/page.xhtml");
        context = mock(FacesContext.class);
        when(context.getExternalContext()).thenReturn(externalContext);
        when(context.getApplication()).thenReturn(application);
        when(context.getViewRoot()).thenReturn(viewRoot);
        when(context.getAttributes()).thenReturn(attributes);
        requestParameters.put(TO_FLOW_DOCUMENT_ID_REQUEST_PARAM_NAME, "x");
    }

    @Test
    void clientWindowTransitionIgnoresMissingReturnDepth() {
        flowHandler.clientWindowTransition(context);

        assertFalse(attributes.containsKey(FLOW_RETURN_DEPTH_PARAM_NAME));
    }

    @Test
    void clientWindowTransitionIgnoresNonNumericReturnDepth() {
        requestParameters.put(FLOW_RETURN_DEPTH_PARAM_NAME, "abc");

        flowHandler.clientWindowTransition(context);

        assertFalse(attributes.containsKey(FLOW_RETURN_DEPTH_PARAM_NAME));
    }

}

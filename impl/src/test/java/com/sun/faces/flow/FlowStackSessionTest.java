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

package com.sun.faces.flow;

import static com.sun.faces.config.WebConfiguration.WebContextInitParameter.NumberOfClientWindows;
import static com.sun.faces.flow.FlowHandlerImpl.FLOW_RETURN_DEPTH_PARAM_NAME;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.sun.faces.config.WebConfiguration;

import jakarta.el.MethodExpression;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.flow.Flow;
import jakarta.faces.flow.FlowCallNode;
import jakarta.faces.lifecycle.ClientWindow;

/**
 * The flow stack of a client window lives in the session only while a flow is on it. Reading the current flow keeps
 * nothing in the session, an entered flow is current while its initializer runs, popping the last flow removes the
 * flow stack, and a return pops the requested return depth, but never more flows than there are on the flow stack.
 * Only the flow stacks of the most recently used {@code jakarta.faces.NUMBER_OF_CLIENT_WINDOWS} client windows are
 * kept: the flow scopes of the least recently used one are destroyed when another client window needs room.
 */
class FlowStackSessionTest {

    private static final String FLOW_STACK_KEY = "window_flowStack";
    private static final int RETURN_DEPTH_BEYOND_FLOW_STACK = 1000;
    private static final int NUMBER_OF_CLIENT_WINDOWS = 2;

    private final CountingSessionMap sessionMap = new CountingSessionMap();
    private final Map<Object, Object> attributes = new HashMap<>();
    private final ClientWindow clientWindow = mock(ClientWindow.class);
    private FacesContext context;
    private FlowHandlerImpl flowHandler;
    private MockedStatic<FlowCDIContext> flowCDIContext;
    private MockedStatic<WebConfiguration> webConfiguration;

    @BeforeEach
    void setUp() throws Exception {
        when(clientWindow.getId()).thenReturn("window");
        ExternalContext externalContext = mock(ExternalContext.class);
        when(externalContext.getClientWindow()).thenReturn(clientWindow);
        when(externalContext.getSessionMap()).thenReturn(sessionMap);
        Object session = new Object();
        when(externalContext.getSession(false)).thenReturn(session);
        when(externalContext.getSession(true)).thenReturn(session);
        when(externalContext.getRequestParameterMap()).thenReturn(Map.of());
        context = mock(FacesContext.class);
        when(context.getExternalContext()).thenReturn(externalContext);
        when(context.getAttributes()).thenReturn(attributes);

        flowHandler = new FlowHandlerImpl();
        Field flowFeatureIsEnabled = FlowHandlerImpl.class.getDeclaredField("flowFeatureIsEnabled");
        flowFeatureIsEnabled.setAccessible(true);
        flowFeatureIsEnabled.set(flowHandler, true);
        flowCDIContext = mockStatic(FlowCDIContext.class);
        WebConfiguration configuration = mock(WebConfiguration.class);
        when(configuration.getOptionValue(NumberOfClientWindows)).thenReturn(String.valueOf(NUMBER_OF_CLIENT_WINDOWS));
        webConfiguration = mockStatic(WebConfiguration.class);
        webConfiguration.when(() -> WebConfiguration.getInstance(any(ExternalContext.class))).thenReturn(configuration);
    }

    @AfterEach
    void tearDown() {
        webConfiguration.close();
        flowCDIContext.close();
    }

    @Test
    void readingTheCurrentFlowKeepsNothingInTheSession() {
        flowHandler.getCurrentFlow(context);
        flowHandler.isActive(context, "", "flow");
        flowHandler.getLastDisplayedViewId(context);

        assertTrue(sessionMap.isEmpty());
    }

    @Test
    void enteredFlowIsCurrentWhileItsInitializerRuns() {
        Flow flow = mock(Flow.class);
        MethodExpression initializer = mock(MethodExpression.class);
        Flow[] currentFlowInInitializer = new Flow[1];
        when(initializer.invoke(any(), any())).thenAnswer(invocation -> currentFlowInInitializer[0] = flowHandler.getCurrentFlow(context));
        when(flow.getInitializer()).thenReturn(initializer);

        flowHandler.transition(context, null, flow, null, "/flow.xhtml");

        assertSame(flow, currentFlowInInitializer[0]);
    }

    @Test
    void returnWithinFlowStackPopsOnlyTheRequestedDepth() {
        Flow outer = mock(Flow.class);
        Flow inner = mock(Flow.class);
        pushFlows(outer, inner);
        attributes.put(FLOW_RETURN_DEPTH_PARAM_NAME, 1);

        flowHandler.transition(context, inner, null, null, "/outer.xhtml");

        assertSame(outer, flowHandler.getCurrentFlow(context));
    }

    @Test
    void poppingTheLastFlowRemovesTheFlowStackFromTheSession() {
        Flow flow = pushedFlow();
        attributes.put(FLOW_RETURN_DEPTH_PARAM_NAME, 1);

        flowHandler.transition(context, flow, null, null, "/return.xhtml");

        assertFalse(sessionMap.containsKey(FLOW_STACK_KEY));
    }

    @Test
    void returnBeyondFlowStackPopsOnlyTheFlowsOnIt() {
        Flow flow = pushedFlow();
        attributes.put(FLOW_RETURN_DEPTH_PARAM_NAME, RETURN_DEPTH_BEYOND_FLOW_STACK);

        flowHandler.transition(context, flow, null, null, "/return.xhtml");

        assertEquals(1, sessionMap.writes);
    }

    @Test
    void leastRecentlyUsedClientWindowLosesItsFlowStackAndFlowScopes() {
        Flow first = enterFlowIn("first");
        enterFlowIn("second");

        enterFlowIn("third");

        assertFalse(sessionMap.containsKey("first_flowStack"));
        assertTrue(sessionMap.containsKey("second_flowStack"));
        assertTrue(sessionMap.containsKey("third_flowStack"));
        flowCDIContext.verify(() -> FlowCDIContext.flowEvicted(context, "first", first, 1));
    }

    @Test
    void evictedNestedFlowStackDestroysEachFlowScopeAtItsDepth() {
        Flow outer = enterFlowIn("first");
        Flow inner = mock(Flow.class);
        when(outer.getFlowCall(inner)).thenReturn(mock(FlowCallNode.class));
        flowHandler.transition(context, outer, inner, null, "/inner.xhtml");
        enterFlowIn("second");

        enterFlowIn("third");

        flowCDIContext.verify(() -> FlowCDIContext.flowEvicted(context, "first", inner, 2));
        flowCDIContext.verify(() -> FlowCDIContext.flowEvicted(context, "first", outer, 1));
    }

    @Test
    void clientWindowInUseKeepsItsFlowStack() {
        enterFlowIn("first");
        Flow second = enterFlowIn("second");
        when(clientWindow.getId()).thenReturn("first");
        flowHandler.clientWindowTransition(context);

        enterFlowIn("third");

        assertTrue(sessionMap.containsKey("first_flowStack"));
        assertFalse(sessionMap.containsKey("second_flowStack"));
        flowCDIContext.verify(() -> FlowCDIContext.flowEvicted(context, "second", second, 1));
    }

    @Test
    void exitedFlowFreesTheRoomOfItsClientWindow() {
        Flow first = enterFlowIn("first");
        attributes.put(FLOW_RETURN_DEPTH_PARAM_NAME, 1);
        flowHandler.transition(context, first, null, null, "/return.xhtml");
        attributes.remove(FLOW_RETURN_DEPTH_PARAM_NAME);
        enterFlowIn("second");

        enterFlowIn("third");

        flowCDIContext.verify(() -> FlowCDIContext.flowEvicted(any(), any(), any(), anyInt()), never());
    }

    private Flow enterFlowIn(String clientWindowId) {
        when(clientWindow.getId()).thenReturn(clientWindowId);
        Flow flow = mock(Flow.class);
        flowHandler.transition(context, null, flow, null, "/flow.xhtml");
        return flow;
    }

    private Flow pushedFlow() {
        Flow flow = mock(Flow.class);
        pushFlows(flow);
        return flow;
    }

    private void pushFlows(Flow... flows) {
        FlowHandlerImpl.FlowDeque<Flow> flowStack = new FlowHandlerImpl.FlowDeque<>(FLOW_STACK_KEY);
        for (Flow flow : flows) {
            flowStack.addFirst(flow, "/flow.xhtml");
        }
        sessionMap.put(FLOW_STACK_KEY, flowStack);
        sessionMap.writes = 0;
    }

    private static class CountingSessionMap extends HashMap<String, Object> {

        private static final long serialVersionUID = 1L;

        int writes;

        @Override
        public Object put(String key, Object value) {
            writes++;
            return super.put(key, value);
        }

        @Override
        public Object remove(Object key) {
            writes++;
            return super.remove(key);
        }
    }
}

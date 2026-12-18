/*
 * Copyright (c) Contributors to Eclipse Foundation.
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.faces.application.Application;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.flow.Flow;
import jakarta.faces.flow.FlowHandler;
import jakarta.faces.lifecycle.ClientWindow;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/**
 * Verifies that concurrent requests of the same client window share one flow scope: the per-flow maps and the per-session cleanup lists are created once, not
 * once per request.
 */
class FlowScopeConcurrencyTest {

    private static final int THREADS = 8;
    private static final String BEANS_KEY = "window_flow:0_beans";
    private static final String BEAN_MAP_LIST = FlowCDIContext.class.getPackage().getName() + ".PER_SESSION_BEAN_MAP_LIST";
    private static final String CREATIONAL_LIST = FlowCDIContext.class.getPackage().getName() + ".PER_SESSION_CREATIONAL_LIST";

    @Test
    @SuppressWarnings("unchecked")
    void concurrentRequestsOfTheSameWindowShareOneFlowScope() throws Exception {
        Map<String, Object> sessionMap = new GatedSessionMap();
        FacesContext context = mockFacesContext(sessionMap);
        ExecutorService executor = Executors.newFixedThreadPool(THREADS);

        try {
            List<Future<Map<Object, Object>>> results = new ArrayList<>();

            for (int i = 0; i < THREADS; i++) {
                results.add(executor.submit(() -> {
                    try (MockedStatic<FacesContext> currentInstance = mockStatic(FacesContext.class)) { // static mocks are per thread
                        currentInstance.when(FacesContext::getCurrentInstance).thenReturn(context);
                        return FlowCDIContext.getCurrentFlowScopeAndUpdateSession();
                    }
                }));
            }

            Map<Object, Object> first = results.get(0).get(10, TimeUnit.SECONDS);

            for (Future<Map<Object, Object>> result : results) {
                assertSame(first, result.get(10, TimeUnit.SECONDS));
            }

            assertEquals(List.of(BEANS_KEY), sessionMap.get(BEAN_MAP_LIST));
            assertEquals(List.of("window_flow:0_creational"), sessionMap.get(CREATIONAL_LIST));
        }
        finally {
            executor.shutdownNow();
        }
    }

    private static FacesContext mockFacesContext(Map<String, Object> sessionMap) {
        ClientWindow clientWindow = mock(ClientWindow.class);
        when(clientWindow.getId()).thenReturn("window");
        ExternalContext externalContext = mock(ExternalContext.class);
        when(externalContext.getClientWindow()).thenReturn(clientWindow);
        when(externalContext.getSessionMap()).thenReturn(sessionMap);
        Flow flow = mock(Flow.class);
        when(flow.getClientWindowFlowId(any(ClientWindow.class))).thenAnswer(invocation -> invocation.<ClientWindow>getArgument(0).getId() + "_flow");
        FacesContext context = mock(FacesContext.class);
        FlowHandler flowHandler = mock(FlowHandler.class);
        when(flowHandler.getCurrentFlow(context)).thenReturn(flow);
        Application application = mock(Application.class);
        when(application.getFlowHandler()).thenReturn(flowHandler);
        when(context.getApplication()).thenReturn(application);
        when(context.getExternalContext()).thenReturn(externalContext);
        return context;
    }

    /**
     * Session map with atomic putIfAbsent/computeIfAbsent, as SessionMap since #6225, which lets all threads read the missing per-flow bean map before any of
     * them creates it: the widest possible race, every time.
     */
    @SuppressWarnings("serial")
    private static final class GatedSessionMap extends ConcurrentHashMap<String, Object> {

        private final CyclicBarrier allRead = new CyclicBarrier(THREADS);
        private final AtomicInteger reads = new AtomicInteger();

        @Override
        public Object get(Object key) {
            Object value = super.get(key);

            if (value == null && BEANS_KEY.equals(key) && reads.incrementAndGet() <= THREADS) {
                try {
                    allRead.await(10, TimeUnit.SECONDS);
                }
                catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            }

            return value;
        }

    }

}

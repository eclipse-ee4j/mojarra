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
package org.glassfish.mojarra.context;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.faces.application.ProjectStage;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.junit.jupiter.api.Test;

/**
 * Verifies that {@link ApplicationMap} and {@link SessionMap} make {@link Map#putIfAbsent(Object, Object)} and
 * {@link Map#computeIfAbsent(Object, java.util.function.Function)} atomic, which the default implementations of {@link Map} are not.
 */
class ContextMapAtomicPutTest {

    private static final int THREADS = 16;
    private static final String KEY = "key";

    @Test
    void applicationMapComputeIfAbsentInvokesMappingFunctionOnce() throws Exception {
        ApplicationMap map = new ApplicationMap(mockServletContext());
        assertMappingFunctionInvokedOnce(map);
    }

    @Test
    void sessionMapComputeIfAbsentInvokesMappingFunctionOnce() throws Exception {
        SessionMap map = new SessionMap(mockRequest(mockSession()), ProjectStage.Production);
        assertMappingFunctionInvokedOnce(map);
    }

    @Test
    void applicationMapPutIfAbsentKeepsFirstValue() {
        ApplicationMap map = new ApplicationMap(mockServletContext());
        assertPutIfAbsentKeepsFirstValue(map);
    }

    @Test
    void sessionMapPutIfAbsentKeepsFirstValue() {
        SessionMap map = new SessionMap(mockRequest(mockSession()), ProjectStage.Production);
        assertPutIfAbsentKeepsFirstValue(map);
    }

    @Test
    void applicationMapComputeIfAbsentRecordsNoMappingForNull() {
        ApplicationMap map = new ApplicationMap(mockServletContext());
        assertNull(map.computeIfAbsent(KEY, key -> null));
        assertFalse(map.containsKey(KEY));
    }

    @Test
    void sessionMapComputeIfAbsentRecordsNoMappingForNull() {
        SessionMap map = new SessionMap(mockRequest(mockSession()), ProjectStage.Production);
        assertNull(map.computeIfAbsent(KEY, key -> null));
        assertFalse(map.containsKey(KEY));
    }

    private static void assertMappingFunctionInvokedOnce(Map<String, Object> map) throws Exception {
        AtomicInteger invocations = new AtomicInteger();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(THREADS);

        try {
            List<Future<Object>> results = new ArrayList<>();

            for (int i = 0; i < THREADS; i++) {
                results.add(executor.submit(() -> {
                    start.await();
                    return map.computeIfAbsent(KEY, key -> {
                        invocations.incrementAndGet();
                        sleep(); // widens the window between the check and the put
                        return new Object();
                    });
                }));
            }

            start.countDown();
            Object first = results.get(0).get(10, TimeUnit.SECONDS);

            for (Future<Object> result : results) {
                assertSame(first, result.get(10, TimeUnit.SECONDS));
            }

            assertEquals(1, invocations.get());
            assertSame(first, map.get(KEY));
        }
        finally {
            executor.shutdownNow();
        }
    }

    private static void assertPutIfAbsentKeepsFirstValue(Map<String, Object> map) {
        Object first = new Object();
        assertNull(map.putIfAbsent(KEY, first));
        assertSame(first, map.putIfAbsent(KEY, new Object()));
        assertSame(first, map.get(KEY));
    }

    private static void sleep() {
        try {
            Thread.sleep(50);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static ServletContext mockServletContext() {
        Map<String, Object> attributes = new ConcurrentHashMap<>();
        ServletContext servletContext = mock(ServletContext.class);
        when(servletContext.getAttribute(anyString())).thenAnswer(invocation -> attributes.get(invocation.<String>getArgument(0)));
        doAnswer(invocation -> setAttribute(attributes, invocation.getArgument(0), invocation.getArgument(1))).when(servletContext)
            .setAttribute(anyString(), any());
        return servletContext;
    }

    private static HttpSession mockSession() {
        Map<String, Object> attributes = new ConcurrentHashMap<>();
        HttpSession session = mock(HttpSession.class);
        when(session.getAttribute(anyString())).thenAnswer(invocation -> attributes.get(invocation.<String>getArgument(0)));
        doAnswer(invocation -> setAttribute(attributes, invocation.getArgument(0), invocation.getArgument(1))).when(session).setAttribute(anyString(), any());
        SessionMap.createMutex(session);
        return session;
    }

    private static HttpServletRequest mockRequest(HttpSession session) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getSession(anyBoolean())).thenReturn(session);
        return request;
    }

    private static Object setAttribute(Map<String, Object> attributes, String name, Object value) {
        if (value == null) {
            attributes.remove(name); // as per Servlet spec, setting null is the same as removing
        }
        else {
            attributes.put(name, value);
        }
        return null;
    }

}

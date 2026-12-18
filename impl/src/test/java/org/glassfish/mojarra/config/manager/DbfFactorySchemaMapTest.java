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
package org.glassfish.mojarra.config.manager;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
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

import javax.xml.validation.Schema;

import jakarta.servlet.ServletContext;

import org.junit.jupiter.api.Test;

/**
 * Verifies that threads which concurrently find no schema map in the servlet context end up with one map, so each schema is compiled once.
 */
class DbfFactorySchemaMapTest {

    private static final int THREADS = 4;
    private static final String SCHEMA_MAP = "org.glassfish.mojarra.config.schemaMap";

    @Test
    void concurrentThreadsShareOneSchemaMap() throws Exception {
        ServletContext servletContext = mockServletContext();
        ExecutorService executor = Executors.newFixedThreadPool(THREADS);

        try {
            List<Future<Schema>> results = new ArrayList<>();

            for (int i = 0; i < THREADS; i++) {
                results.add(executor.submit(() -> DbfFactory.getSchema(servletContext, FacesSchema.FACELET_TAGLIB_40)));
            }

            Schema first = results.get(0).get(30, TimeUnit.SECONDS);

            for (Future<Schema> result : results) {
                assertSame(first, result.get(30, TimeUnit.SECONDS));
            }

            verify(servletContext, times(1)).setAttribute(eq(SCHEMA_MAP), any());
        }
        finally {
            executor.shutdownNow();
        }
    }

    /**
     * Servlet context whose first reads of the schema map wait for each other: all threads find no map before any of them creates it, the widest possible race,
     * every time.
     */
    private static ServletContext mockServletContext() {
        Map<String, Object> attributes = new ConcurrentHashMap<>();
        CyclicBarrier allRead = new CyclicBarrier(THREADS);
        AtomicInteger reads = new AtomicInteger();
        ServletContext servletContext = mock(ServletContext.class);

        when(servletContext.getAttribute(anyString())).thenAnswer(invocation -> {
            Object value = attributes.get(invocation.<String>getArgument(0));
            if (value == null && SCHEMA_MAP.equals(invocation.getArgument(0)) && reads.incrementAndGet() <= THREADS) {
                allRead.await(10, TimeUnit.SECONDS);
            }
            return value;
        });
        doAnswer(invocation -> attributes.put(invocation.getArgument(0), invocation.getArgument(1))).when(servletContext).setAttribute(anyString(), any());
        return servletContext;
    }

}

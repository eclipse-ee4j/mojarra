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
package org.glassfish.mojarra.cdi.clientwindow;

import static java.util.Collections.emptyEnumeration;
import static org.glassfish.mojarra.RIConstants.CDI_BEAN_MANAGER;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import jakarta.enterprise.context.spi.CreationalContext;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.PassivationCapable;
import jakarta.enterprise.inject.spi.el.ELAwareBeanManager;
import jakarta.faces.application.ProjectStage;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.lifecycle.ClientWindow;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.glassfish.mojarra.context.SessionMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/**
 * The first @ClientWindowScoped CDI bean of a session must be kept even when it is created before any other one was looked up, and concurrent requests of the
 * same session in different client windows must all find their bean back.
 */
public class ClientWindowScopeContextManagerTest {

    private static final int CONCURRENT_REQUESTS = 8; // Below the default org.glassfish.mojarra.numberOfClientWindows of 10, so that none is evicted.
    private static final int CONTENTION_ROUNDS = 5;
    private static final long RUN_TIMEOUT_SECONDS = 10;

    private MockedStatic<FacesContext> mockedStaticFacesContext;
    private ServletContext servletContext;
    private Map<String, Object> applicationMap;
    private Map<Object, Object> facesContextAttributes;
    private HttpSession session;
    private Map<String, Object> sessionMap;

    @BeforeEach
    public void setup() {
        mockedStaticFacesContext = mockStatic(FacesContext.class);
        facesContextAttributes = new HashMap<>();
        facesContextAttributes.put(CDI_BEAN_MANAGER, mock(ELAwareBeanManager.class));
        applicationMap = new HashMap<>();

        servletContext = mock(ServletContext.class);
        when(servletContext.getInitParameterNames()).thenReturn(emptyEnumeration());
        when(servletContext.getInitParameter(any())).thenReturn(null);

        newSession();
        FacesContext facesContext = mockFacesContext("constructor", new CountDownLatch(0));
        mockedStaticFacesContext.when(FacesContext::getCurrentInstance).thenReturn(facesContext);
    }

    @AfterEach
    public void teardown() {
        mockedStaticFacesContext.close();
    }

    @Test
    @SuppressWarnings("unchecked")
    public void firstBeanOfSessionIsKeptWhenCreatedBeforeAnyLookup() {
        ClientWindowScopeContextManager contextManager = new ClientWindowScopeContextManager();
        FacesContext facesContext = mockFacesContext("window", new CountDownLatch(0));
        Bean<Object> contextual = mockContextual();

        Object instance = contextManager.createBean(facesContext, contextual, mock(CreationalContext.class));

        assertSame(instance, contextManager.getBean(facesContext, contextual));
    }

    @Test
    @SuppressWarnings("unchecked")
    public void concurrentFirstBeansOfSessionAreAllKept() throws Exception {
        for (int round = 0; round < CONTENTION_ROUNDS; round++) {
            newSession();
            ClientWindowScopeContextManager contextManager = new ClientWindowScopeContextManager();
            CountDownLatch lookedUp = new CountDownLatch(CONCURRENT_REQUESTS);
            Bean<Object> contextual = mockContextual();
            ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_REQUESTS);

            try {
                List<FacesContext> facesContexts = new ArrayList<>();
                List<Future<Object>> instances = new ArrayList<>();

                for (int i = 0; i < CONCURRENT_REQUESTS; i++) {
                    FacesContext facesContext = mockFacesContext("window" + i, lookedUp);
                    facesContexts.add(facesContext);
                    instances.add(executor.submit(() -> { // As ClientWindowScopeContext#get(Contextual, CreationalContext) does.
                        Object instance = contextManager.getBean(facesContext, contextual);
                        return instance != null ? instance : contextManager.createBean(facesContext, contextual, mock(CreationalContext.class));
                    }));
                }

                for (int i = 0; i < CONCURRENT_REQUESTS; i++) {
                    Object instance = instances.get(i).get(RUN_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                    assertSame(
                        instance, contextManager.getBean(facesContexts.get(i), contextual),
                        "@ClientWindowScoped bean of request " + i + " must be found back, but its context map was replaced in round " + round
                    );
                }
            }
            finally {
                executor.shutdownNow();
            }
        }
    }

    /**
     * Replaces the session with a new one, so that the next round starts again without client window scope contexts.
     */
    private void newSession() {
        Map<String, Object> attributes = new ConcurrentHashMap<>();
        session = mock(HttpSession.class);
        when(session.getAttribute(anyString())).thenAnswer(invocation -> attributes.get(invocation.<String>getArgument(0)));
        doAnswer(invocation -> {
            String name = invocation.getArgument(0);
            Object value = invocation.getArgument(1);

            if (value == null) {
                attributes.remove(name);
            }
            else {
                attributes.put(name, value);
            }

            return null;
        }).when(session).setAttribute(anyString(), any());
        SessionMap.createMutex(session);

        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getSession(anyBoolean())).thenReturn(session);
        sessionMap = new SessionMap(request, ProjectStage.Production);
    }

    /**
     * Each request has its own client window, but they all share the session. The id of the client window is first returned once all requests asked for it,
     * which is right after they looked up the client window scope contexts of the session, so that they all do that at the same time.
     */
    private FacesContext mockFacesContext(String clientWindowId, CountDownLatch lookedUp) {
        ClientWindow clientWindow = mock(ClientWindow.class);
        when(clientWindow.getId()).thenAnswer(invocation -> {
            lookedUp.countDown();
            lookedUp.await(RUN_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return clientWindowId;
        });

        HttpSession requestSession = session;
        Map<String, Object> requestSessionMap = sessionMap;
        ExternalContext externalContext = mock(ExternalContext.class);
        when(externalContext.getContext()).thenReturn(servletContext);
        when(externalContext.getApplicationMap()).thenReturn(applicationMap);
        when(externalContext.getSession(anyBoolean())).thenReturn(requestSession);
        when(externalContext.getSessionMap()).thenReturn(requestSessionMap);
        when(externalContext.getClientWindow()).thenReturn(clientWindow);

        FacesContext facesContext = mock(FacesContext.class);
        when(facesContext.getExternalContext()).thenReturn(externalContext);
        when(facesContext.getAttributes()).thenReturn(facesContextAttributes);
        return facesContext;
    }

    @SuppressWarnings("unchecked")
    private static Bean<Object> mockContextual() {
        Bean<Object> contextual = mock(Bean.class, withSettings().extraInterfaces(PassivationCapable.class));
        when(((PassivationCapable) contextual).getId()).thenReturn("bean");
        when(contextual.create(any())).thenAnswer(invocation -> new Object());
        return contextual;
    }

}

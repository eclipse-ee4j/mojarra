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
package org.glassfish.mojarra.application.view;

import static java.util.Collections.emptyEnumeration;
import static org.glassfish.mojarra.RIConstants.CDI_BEAN_MANAGER;
import static org.glassfish.mojarra.application.view.ViewScopeManager.VIEW_MAP_ID;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
import jakarta.faces.component.TransientStateHelper;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;

import org.glassfish.mojarra.context.SessionMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/**
 * Concurrent requests of the same session which create the first @ViewScoped CDI bean of that session must all find their bean back: none of them may replace
 * the map of active view scope contexts which another one already put in the session.
 */
public class ViewScopeContextManagerTest {

    private static final int CONCURRENT_REQUESTS = 16;
    private static final int CONTENTION_ROUNDS = 5;
    private static final long RUN_TIMEOUT_SECONDS = 10;

    private MockedStatic<FacesContext> mockedStaticFacesContext;
    private ExternalContext externalContext;
    private Map<Object, Object> facesContextAttributes;

    @BeforeEach
    public void setup() {
        mockedStaticFacesContext = mockStatic(FacesContext.class);
        facesContextAttributes = new HashMap<>();
        facesContextAttributes.put(CDI_BEAN_MANAGER, mock(ELAwareBeanManager.class));

        ServletContext servletContext = mock(ServletContext.class);
        when(servletContext.getInitParameterNames()).thenReturn(emptyEnumeration());
        when(servletContext.getInitParameter(any())).thenReturn(null);

        externalContext = mock(ExternalContext.class);
        when(externalContext.getContext()).thenReturn(servletContext);
        when(externalContext.getApplicationMap()).thenReturn(new HashMap<>());

        FacesContext facesContext = mockFacesContext("constructor");
        mockedStaticFacesContext.when(FacesContext::getCurrentInstance).thenReturn(facesContext);
    }

    @AfterEach
    public void teardown() {
        mockedStaticFacesContext.close();
    }

    @Test
    @SuppressWarnings("unchecked")
    public void concurrentFirstBeansOfSessionAreAllKept() throws Exception {
        for (int round = 0; round < CONTENTION_ROUNDS; round++) {
            newSession();
            ViewScopeContextManager contextManager = new ViewScopeContextManager();
            CountDownLatch created = new CountDownLatch(CONCURRENT_REQUESTS);
            Bean<Object> contextual = mockContextual(created);
            ExecutorService executor = Executors.newFixedThreadPool(CONCURRENT_REQUESTS);

            try {
                List<FacesContext> facesContexts = new ArrayList<>();
                List<Future<Object>> instances = new ArrayList<>();

                for (int i = 0; i < CONCURRENT_REQUESTS; i++) {
                    FacesContext facesContext = mockFacesContext("view" + i);
                    facesContexts.add(facesContext);
                    instances.add(executor.submit(() -> contextManager.createBean(facesContext, contextual, mock(CreationalContext.class))));
                }

                for (int i = 0; i < CONCURRENT_REQUESTS; i++) {
                    Object instance = instances.get(i).get(RUN_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                    assertSame(
                        instance, contextManager.getBean(facesContexts.get(i), contextual),
                        "@ViewScoped bean of request " + i + " must be found back, but its context map was replaced in round " + round
                    );
                }
            }
            finally {
                executor.shutdownNow();
            }

            assertTrue(created.await(0, TimeUnit.SECONDS));
        }
    }

    /**
     * Replaces the session with a new one, so that the next round starts again without active view scope contexts.
     */
    private void newSession() {
        Map<String, Object> attributes = new ConcurrentHashMap<>();
        HttpSession session = mock(HttpSession.class);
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

        when(externalContext.getSession(anyBoolean())).thenReturn(session);
        when(externalContext.getSessionMap()).thenReturn(new SessionMap(request, ProjectStage.Production));
    }

    /**
     * Each request has its own view, but they all share the external context and therefore the session.
     */
    private FacesContext mockFacesContext(String viewMapId) {
        TransientStateHelper transientStateHelper = mock(TransientStateHelper.class);
        when(transientStateHelper.getTransient(VIEW_MAP_ID)).thenReturn(viewMapId);

        Map<String, Object> viewMap = new ConcurrentHashMap<>();
        UIViewRoot viewRoot = mock(UIViewRoot.class);
        when(viewRoot.getTransientStateHelper()).thenReturn(transientStateHelper);
        when(viewRoot.getViewMap(anyBoolean())).thenReturn(viewMap);

        FacesContext facesContext = mock(FacesContext.class);
        when(facesContext.getExternalContext()).thenReturn(externalContext);
        when(facesContext.getAttributes()).thenReturn(facesContextAttributes);
        when(facesContext.getViewRoot()).thenReturn(viewRoot);
        return facesContext;
    }

    /**
     * The contextual creates a new instance only once all requests arrived, so that they all look up the active view scope contexts of the session at the same
     * time.
     */
    @SuppressWarnings("unchecked")
    private static Bean<Object> mockContextual(CountDownLatch created) {
        Bean<Object> contextual = mock(Bean.class, withSettings().extraInterfaces(PassivationCapable.class));
        when(((PassivationCapable) contextual).getId()).thenReturn("bean");
        when(contextual.getBeanClass()).thenAnswer(invocation -> Object.class); // as every Bean, it has a bean class
        when(contextual.create(any())).thenAnswer(invocation -> {
            created.countDown();
            created.await(RUN_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return new Object();
        });
        return contextual;
    }

}

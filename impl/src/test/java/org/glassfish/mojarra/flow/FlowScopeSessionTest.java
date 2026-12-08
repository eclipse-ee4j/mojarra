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

import static org.glassfish.mojarra.RIConstants.CDI_BEAN_MANAGER;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.enterprise.context.spi.CreationalContext;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.el.ELAwareBeanManager;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.flow.Flow;
import jakarta.faces.lifecycle.ClientWindow;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionEvent;

import org.glassfish.mojarra.cdi.CdiUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/**
 * Destroying the flow scope of a flow, because the flow is exited or because its client window lost its room, destroys its beans and leaves nothing of it in
 * the session: neither its bean maps nor their names in the lists which are cleaned up when the session is destroyed. Destroying the session skips a listed
 * name whose map is already gone.
 */
class FlowScopeSessionTest {

    private static final String BEAN_ID = "bean";
    private static final String BEAN_MAP_LIST = FlowCDIContext.class.getPackage().getName() + ".PER_SESSION_BEAN_MAP_LIST";
    private static final String CREATIONAL_LIST = FlowCDIContext.class.getPackage().getName() + ".PER_SESSION_CREATIONAL_LIST";

    private final Map<String, Object> sessionMap = new HashMap<>();
    private final Object bean = new Object();
    private final CreationalContext<?> creational = mock(CreationalContext.class);
    private final Bean<Object> owner = mockBean();
    private final Flow flow = mock(Flow.class);
    private FacesContext context;
    private MockedStatic<FacesContext> currentInstance;
    private MockedStatic<CdiUtils> cdiUtils;

    @SuppressWarnings("unchecked")
    private static Bean<Object> mockBean() {
        return mock(Bean.class);
    }

    @BeforeEach
    void setUp() {
        ClientWindow clientWindow = mock(ClientWindow.class);
        when(clientWindow.getId()).thenReturn("window");
        ExternalContext externalContext = mock(ExternalContext.class);
        when(externalContext.getClientWindow()).thenReturn(clientWindow);
        when(externalContext.getSessionMap()).thenReturn(sessionMap);
        ELAwareBeanManager beanManager = mock(ELAwareBeanManager.class);
        doReturn(owner).when(beanManager).getPassivationCapableBean(BEAN_ID);
        Map<Object, Object> attributes = new HashMap<>();
        attributes.put(CDI_BEAN_MANAGER, beanManager);
        context = mock(FacesContext.class);
        when(context.getExternalContext()).thenReturn(externalContext);
        when(context.getAttributes()).thenReturn(attributes);
        when(flow.getId()).thenReturn("flow");
        when(flow.getClientWindowFlowId(any(ClientWindow.class))).thenAnswer(invocation -> invocation.<ClientWindow>getArgument(0).getId() + "_flow");

        currentInstance = mockStatic(FacesContext.class);
        currentInstance.when(FacesContext::getCurrentInstance).thenReturn(context);
        cdiUtils = mockStatic(CdiUtils.class);
        cdiUtils.when(() -> CdiUtils.getBeanReference(beanManager, FlowCDIEventFireHelperImpl.class)).thenReturn(mock(FlowCDIEventFireHelperImpl.class));
    }

    @AfterEach
    void tearDown() {
        cdiUtils.close();
        currentInstance.close();
    }

    @Test
    void exitedFlowLeavesNothingOfItsFlowScopeInTheSession() {
        putFlowScope("window_flow:1");

        FlowCDIContext.flowExited(flow, 1);

        assertFlowScopeDestroyed();
    }

    @Test
    void evictedFlowLeavesNothingOfItsFlowScopeInTheSession() {
        putFlowScope("other_flow:1");

        FlowCDIContext.flowEvicted(context, "other", flow, 1);

        assertFlowScopeDestroyed();
    }

    @Test
    void destroyedSessionSkipsListedNamesWithoutMap() {
        putFlowScope("window_flow:1");
        sessionMap.remove("window_flow:1_beans");
        sessionMap.remove("window_flow:1_creational");
        HttpSession session = mock(HttpSession.class);
        when(session.getAttribute(any(String.class))).thenAnswer(invocation -> sessionMap.get(invocation.<String>getArgument(0)));

        FlowCDIContext.sessionDestroyed(new HttpSessionEvent(session));

        verify(session).removeAttribute(BEAN_MAP_LIST);
        verify(session).removeAttribute(CREATIONAL_LIST);
        verify(session, never()).removeAttribute("window_flow:1_beans");
    }

    @SuppressWarnings("unchecked")
    private void assertFlowScopeDestroyed() {
        verify(owner).destroy(bean, (CreationalContext<Object>) creational);
        assertEquals(Set.of(BEAN_MAP_LIST, CREATIONAL_LIST), sessionMap.keySet());
        assertTrue(((List<String>) sessionMap.get(BEAN_MAP_LIST)).isEmpty());
        assertTrue(((List<String>) sessionMap.get(CREATIONAL_LIST)).isEmpty());
    }

    private void putFlowScope(String key) {
        Map<String, Object> beans = new ConcurrentHashMap<>();
        beans.put(BEAN_ID, bean);
        Map<String, Object> creationals = new ConcurrentHashMap<>();
        creationals.put(BEAN_ID, creational);
        sessionMap.put(key + "_beans", beans);
        sessionMap.put(key + "_creational", creationals);
        sessionMap.put(BEAN_MAP_LIST, new ArrayList<>(List.of(key + "_beans")));
        sessionMap.put(CREATIONAL_LIST, new ArrayList<>(List.of(key + "_creational")));
    }

}

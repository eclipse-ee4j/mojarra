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

package com.sun.faces.application.view;

import static com.sun.faces.application.view.ViewScopeManager.VIEW_MAP_ID;
import static com.sun.faces.config.WebConfiguration.BooleanWebContextInitParameter.EnableDistributable;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import com.sun.faces.RIConstants;
import com.sun.faces.config.WebConfiguration;

import jakarta.enterprise.context.spi.Contextual;
import jakarta.enterprise.context.spi.CreationalContext;
import jakarta.enterprise.inject.spi.Bean;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.PassivationCapable;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;

/**
 * The session holds the bean contexts of a view only while its view map is active: looking up a bean creates none,
 * and clearing the view map removes them.
 */
class ViewScopeContextManagerSessionTest {

    private static final String ACTIVE_VIEW_CONTEXTS = "com.sun.faces.application.view.activeViewContexts";
    private static final String WEB_CONFIG_KEY = "com.sun.faces.config.WebConfiguration";

    private final Map<Object, Map<String, Object>> activeViewContexts = new ConcurrentHashMap<>();
    private final Map<String, Object> viewMap = new HashMap<>();
    private final Map<String, Object> sessionMap = spy(new HashMap<>());
    private final WebConfiguration webConfiguration = mock(WebConfiguration.class);
    private final BeanManager beanManager = mock(BeanManager.class);
    private FacesContext facesContext;

    @BeforeEach
    void setUp() {
        sessionMap.put(ACTIVE_VIEW_CONTEXTS, activeViewContexts);
        Map<String, Object> applicationMap = new HashMap<>();
        applicationMap.put(WEB_CONFIG_KEY, webConfiguration);
        Map<Object, Object> attributes = new HashMap<>();
        attributes.put(RIConstants.CDI_BEAN_MANAGER, beanManager);

        ExternalContext externalContext = mock(ExternalContext.class);
        when(externalContext.getSessionMap()).thenReturn(sessionMap);
        when(externalContext.getApplicationMap()).thenReturn(applicationMap);
        when(externalContext.getSession(false)).thenReturn(new Object());
        when(externalContext.getSession(true)).thenReturn(new Object());

        UIViewRoot viewRoot = mock(UIViewRoot.class, RETURNS_DEEP_STUBS);
        when(viewRoot.getTransientStateHelper().getTransient(VIEW_MAP_ID)).thenReturn("view1");
        when(viewRoot.getViewMap(true)).thenReturn(viewMap);

        facesContext = mock(FacesContext.class);
        when(facesContext.getExternalContext()).thenReturn(externalContext);
        when(facesContext.getAttributes()).thenReturn(attributes);
        when(facesContext.getViewRoot()).thenReturn(viewRoot);
        clearInvocations(sessionMap);
    }

    @Test
    void gettingABeanCreatesNoBeanContexts() {
        Contextual<?> contextual = mock(Contextual.class, withSettings().extraInterfaces(PassivationCapable.class));
        when(((PassivationCapable) contextual).getId()).thenReturn("bean1");

        assertNull(newManager().getBean(facesContext, contextual));
        assertTrue(activeViewContexts.isEmpty(), "bean contexts after getBean: " + activeViewContexts.keySet());
    }

    @Test
    void clearingAViewMapRemovesItsBeanContexts() {
        activeViewContexts.put("view1", new ConcurrentHashMap<>());

        newManager().clear(facesContext, "view1", new HashMap<>());

        assertTrue(activeViewContexts.isEmpty(), "bean contexts after clear: " + activeViewContexts.keySet());
    }

    @Test
    void clearingAViewMapDestroysItsBeansAndALaterBeanRegistersItAgain() {
        Bean<String> bean = passivationCapableBean();
        CreationalContext<String> creationalContext = creationalContext(bean);
        ViewScopeContextManager manager = newManager();

        manager.createBean(facesContext, bean, creationalContext);
        manager.clear(facesContext, "view1", viewMap);

        verify(bean).destroy(eq("first"), any());
        assertTrue(activeViewContexts.isEmpty(), "bean contexts after clear: " + activeViewContexts.keySet());

        manager.createBean(facesContext, bean, creationalContext);

        assertTrue(activeViewContexts.containsKey("view1"), "bean contexts after createBean: " + activeViewContexts.keySet());
        assertSame("second", manager.getBean(facesContext, bean));
    }

    @Test
    void clearingAViewMapPutsTheBeanContextsInTheSessionAgainOnlyWhenItRemovedThemWhenDistributable() {
        when(webConfiguration.isOptionEnabled(EnableDistributable)).thenReturn(true);
        activeViewContexts.put("view1", new ConcurrentHashMap<>());
        ViewScopeContextManager manager = newManager();

        manager.clear(facesContext, "view1", viewMap);
        manager.clear(facesContext, "view1", viewMap);

        verify(sessionMap).put(ACTIVE_VIEW_CONTEXTS, activeViewContexts);
    }

    @Test
    void creatingBeansPutsTheBeanContextsInTheSessionAgainOnlyWhenItAddedThemWhenDistributable() {
        when(webConfiguration.isOptionEnabled(EnableDistributable)).thenReturn(true);
        Bean<String> bean = passivationCapableBean();
        CreationalContext<String> creationalContext = creationalContext(bean);
        ViewScopeContextManager manager = newManager();

        manager.createBean(facesContext, bean, creationalContext);
        manager.createBean(facesContext, bean, creationalContext);

        verify(sessionMap).put(ACTIVE_VIEW_CONTEXTS, activeViewContexts);
    }

    @SuppressWarnings("unchecked")
    private Bean<String> passivationCapableBean() {
        Bean<String> bean = mock(Bean.class, withSettings().extraInterfaces(PassivationCapable.class));
        when(((PassivationCapable) bean).getId()).thenReturn("bean1");
        doReturn(String.class).when(bean).getBeanClass(); // as every Bean, it has a bean class
        doReturn(bean).when(beanManager).getPassivationCapableBean("bean1");
        return bean;
    }

    @SuppressWarnings("unchecked")
    private static CreationalContext<String> creationalContext(Bean<String> bean) {
        CreationalContext<String> creationalContext = mock(CreationalContext.class);
        when(bean.create(creationalContext)).thenReturn("first", "second");
        return creationalContext;
    }

    private ViewScopeContextManager newManager() {
        try (MockedStatic<FacesContext> current = mockStatic(FacesContext.class)) {
            current.when(FacesContext::getCurrentInstance).thenReturn(facesContext);
            return new ViewScopeContextManager();
        }
    }
}

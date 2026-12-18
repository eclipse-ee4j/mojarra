/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
 * Copyright (c) 1997, 2020 Oracle and/or its affiliates. All rights reserved.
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

import static org.glassfish.mojarra.cdi.CdiUtils.getBeanReference;
import static org.glassfish.mojarra.util.Util.getCdiBeanManager;

import java.io.Serializable;
import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.enterprise.context.ContextNotActiveException;
import jakarta.enterprise.context.spi.Context;
import jakarta.enterprise.context.spi.Contextual;
import jakarta.enterprise.context.spi.CreationalContext;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.BeforeShutdown;
import jakarta.enterprise.inject.spi.PassivationCapable;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.flow.Flow;
import jakarta.faces.flow.FlowHandler;
import jakarta.faces.flow.FlowScoped;
import jakarta.faces.lifecycle.ClientWindow;
import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionEvent;

import org.glassfish.mojarra.RIConstants;

public class FlowCDIContext implements Context, Serializable {

    private static final long serialVersionUID = -7144653402477623609L;
    private static final String FLOW_SCOPE_MAP_KEY = RIConstants.RI_PREFIX + "FLOW_SCOPE_MAP";

    private transient Map<Contextual<?>, FlowBeanInfo> flowIds;

    static class FlowBeanInfo {

        String definingDocumentId;
        String id;

        public FlowBeanInfo(String definingDocumentId, String id) {
            this.definingDocumentId = definingDocumentId;
            this.id = id;
        }

        @Override
        public boolean equals(Object obj) {
            if (obj == null) {
                return false;
            }
            if (getClass() != obj.getClass()) {
                return false;
            }
            final FlowBeanInfo other = (FlowBeanInfo) obj;
            if (definingDocumentId == null ? other.definingDocumentId != null : !definingDocumentId.equals(other.definingDocumentId)) {
                return false;
            }
            if (id == null ? other.id != null : !id.equals(other.id)) {
                return false;
            }
            return true;
        }

        @Override
        public int hashCode() {
            int hash = 7;
            hash = 79 * hash + (definingDocumentId != null ? definingDocumentId.hashCode() : 0);
            hash = 79 * hash + (id != null ? id.hashCode() : 0);
            return hash;
        }

        @Override
        public String toString() {
            return "FlowBeanInfo{" + "definingDocumentId=" + definingDocumentId + ", id=" + id + '}';
        }

    }

    // This should be vended from a factory for decoration purposes.

    FlowCDIContext(Map<Contextual<?>, FlowBeanInfo> flowIds) {
        this.flowIds = new ConcurrentHashMap<>(flowIds);
    }

    private static final String PER_SESSION_BEAN_MAP_LIST = FlowCDIContext.class.getPackage().getName() + ".PER_SESSION_BEAN_MAP_LIST";
    private static final String PER_SESSION_CREATIONAL_LIST = FlowCDIContext.class.getPackage().getName() + ".PER_SESSION_CREATIONAL_LIST";

    // -------------------------------------------------------- Private Methods

    /*
     * Encapsulate access to the two maps we need to provide.
     *
     */
    private static class FlowScopeMapHelper {

        private transient String flowBeansForClientWindowKey;
        private transient String creationalForClientWindowKey;
        private transient final Map<String, Object> sessionMap;

        private FlowScopeMapHelper(FacesContext facesContext) {
            ExternalContext extContext = facesContext.getExternalContext();
            sessionMap = extContext.getSessionMap();

            Flow currentFlow = getCurrentFlow(facesContext);
            int currentFlowDepth = FlowHandlerImpl.getFlowStack(facesContext).getCurrentFlowDepth();

            generateKeyForCDIBeansBelongToAFlow(facesContext, currentFlow, currentFlowDepth);
        }

        private FlowScopeMapHelper(FacesContext facesContext, Flow flow, int flowDepth) {
            ExternalContext extContext = facesContext.getExternalContext();
            sessionMap = extContext.getSessionMap();

            generateKeyForCDIBeansBelongToAFlow(facesContext, flow, flowDepth);
        }

        private void generateKeyForCDIBeansBelongToAFlow(FacesContext facesContext, Flow flow, int flowDepth) {
            if (null != flow) {
                ClientWindow curWindow = facesContext.getExternalContext().getClientWindow();
                if (null == curWindow) {
                    throw new IllegalStateException("Unable to obtain current ClientWindow.  Is the ClientWindow feature enabled?");
                }

                generateKeys(flow.getClientWindowFlowId(curWindow), flowDepth);
            }
            else {
                flowBeansForClientWindowKey = creationalForClientWindowKey = null;
            }
        }

        private FlowScopeMapHelper(FacesContext facesContext, ClientWindow clientWindow, Flow flow, int flowDepth) {
            sessionMap = facesContext.getExternalContext().getSessionMap();
            generateKeys(flow.getClientWindowFlowId(clientWindow), flowDepth);
        }

        private void generateKeys(String clientWindowFlowId, int flowDepth) {
            flowBeansForClientWindowKey = clientWindowFlowId + ":" + flowDepth + "_beans";
            creationalForClientWindowKey = clientWindowFlowId + ":" + flowDepth + "_creational";
        }

        private void createMaps() {
            getFlowScopedBeanMapForCurrentFlow();
            getFlowScopedCreationalMapForCurrentFlow();
        }

        private boolean isFlowExists() {
            return null != flowBeansForClientWindowKey && null != creationalForClientWindowKey;
        }

        @SuppressWarnings("unchecked")
        private Map<String, Object> getFlowScopedBeanMapForCurrentFlow() {
            if (null == flowBeansForClientWindowKey && null == creationalForClientWindowKey) {
                return Collections.emptyMap();
            }
            Map<String, Object> result = (Map<String, Object>) sessionMap.get(flowBeansForClientWindowKey);
            if (null == result) {
                Map<String, Object> newMap = new ConcurrentHashMap<>();
                // atomic since #6225: concurrent requests of the same window must share one map
                result = (Map<String, Object>) sessionMap.putIfAbsent(flowBeansForClientWindowKey, newMap);
                if (null == result) {
                    result = newMap;
                    ensureBeanMapCleanupOnSessionDestroyed(sessionMap, flowBeansForClientWindowKey); // only by the request which created the map
                }
            }
            return result;
        }

        @SuppressWarnings("unchecked")
        private Map<String, CreationalContext<?>> getFlowScopedCreationalMapForCurrentFlow() {
            if (null == flowBeansForClientWindowKey && null == creationalForClientWindowKey) {
                return Collections.emptyMap();
            }
            Map<String, CreationalContext<?>> result = (Map<String, CreationalContext<?>>) sessionMap.get(creationalForClientWindowKey);
            if (null == result) {
                Map<String, CreationalContext<?>> newMap = new ConcurrentHashMap<>();
                // atomic since #6225: concurrent requests of the same window must share one map
                result = (Map<String, CreationalContext<?>>) sessionMap.putIfAbsent(creationalForClientWindowKey, newMap);
                if (null == result) {
                    result = newMap;
                    ensureCreationalCleanupOnSessionDestroyed(sessionMap, creationalForClientWindowKey); // only by the request which created the map
                }
            }
            return result;
        }

        @SuppressWarnings("unchecked")
        private Map<String, Object> findFlowScopedBeanMap() {
            return isFlowExists() ? (Map<String, Object>) sessionMap.get(flowBeansForClientWindowKey) : null;
        }

        @SuppressWarnings("unchecked")
        private Map<String, CreationalContext<?>> findFlowScopedCreationalMap() {
            return isFlowExists() ? (Map<String, CreationalContext<?>>) sessionMap.get(creationalForClientWindowKey) : null;
        }

        private void removeMaps() {
            if (!isFlowExists()) {
                return;
            }

            sessionMap.remove(flowBeansForClientWindowKey);
            sessionMap.remove(creationalForClientWindowKey);
            removeFromList(PER_SESSION_BEAN_MAP_LIST, flowBeansForClientWindowKey);
            removeFromList(PER_SESSION_CREATIONAL_LIST, creationalForClientWindowKey);
        }

        @SuppressWarnings("unchecked")
        private void removeFromList(String listKey, String key) {
            List<String> list = (List<String>) sessionMap.get(listKey);
            if (list == null) {
                return;
            }

            boolean removed;
            synchronized (list) {
                removed = list.removeIf(key::equals);
            }
            if (removed) {
                sessionMap.put(listKey, list);
            }
        }

        private void updateSession() {
            if (flowBeansForClientWindowKey == null && creationalForClientWindowKey == null) {
                return;
            }

            sessionMap.put(flowBeansForClientWindowKey, getFlowScopedBeanMapForCurrentFlow());
            sessionMap.put(creationalForClientWindowKey, getFlowScopedCreationalMapForCurrentFlow());

            Object obj = sessionMap.get(PER_SESSION_BEAN_MAP_LIST);
            if (obj != null) {
                sessionMap.put(PER_SESSION_BEAN_MAP_LIST, obj);
            }

            obj = sessionMap.get(PER_SESSION_CREATIONAL_LIST);
            if (obj != null) {
                sessionMap.put(PER_SESSION_CREATIONAL_LIST, obj);
            }
        }

    }

    private static void ensureBeanMapCleanupOnSessionDestroyed(Map<String, Object> sessionMap, String flowBeansForClientWindow) {
        @SuppressWarnings("unchecked")
        // atomic since #6225: concurrent requests of the same session must share one list
        List<String> beanMapList = (List<String>) sessionMap.computeIfAbsent(PER_SESSION_BEAN_MAP_LIST, key -> new ArrayList<>());

        synchronized (beanMapList) {
            beanMapList.add(flowBeansForClientWindow);
        }
    }

    private static void ensureCreationalCleanupOnSessionDestroyed(Map<String, Object> sessionMap, String creationalForClientWindow) {
        @SuppressWarnings("unchecked")
        // atomic since #6225: concurrent requests of the same session must share one list
        List<String> beanMapList = (List<String>) sessionMap.computeIfAbsent(PER_SESSION_CREATIONAL_LIST, key -> new ArrayList<>());

        synchronized (beanMapList) {
            beanMapList.add(creationalForClientWindow);
        }
    }

    private final void assertNotReleased() {
        if (!isActive()) {
            throw new IllegalStateException();
        }
    }

    private Flow getCurrentFlow() {
        return getCurrentFlow(FacesContext.getCurrentInstance());
    }

    private static Flow getCurrentFlow(FacesContext context) {
        FlowHandler flowHandler = context.getApplication().getFlowHandler();
        if (flowHandler == null) {
            return null;
        }

        return flowHandler.getCurrentFlow(context);
    }

    /*
     * Called from WebappLifecycleListener.sessionDestroyed()
     */
    @SuppressWarnings("unchecked")
    public static void sessionDestroyed(HttpSessionEvent httpSessionEvent) {
        HttpSession session = httpSessionEvent.getSession();

        List<String> beanMapList = (List<String>) session.getAttribute(PER_SESSION_BEAN_MAP_LIST);
        if (beanMapList != null) {
            for (String beanMapName : beanMapList) {
                Map<Contextual<?>, Object> beanMap = (Map<Contextual<?>, Object>) session.getAttribute(beanMapName);
                if (beanMap != null) {
                    beanMap.clear();
                    session.removeAttribute(beanMapName);
                }
            }
            session.removeAttribute(PER_SESSION_BEAN_MAP_LIST);
            beanMapList.clear();
        }

        List<String> creationalList = (List<String>) session.getAttribute(PER_SESSION_CREATIONAL_LIST);
        if (creationalList != null) {
            for (String creationalName : creationalList) {
                Map<Contextual<?>, CreationalContext<?>> creationalMap = (Map<Contextual<?>, CreationalContext<?>>) session.getAttribute(creationalName);
                if (creationalMap != null) {
                    creationalMap.clear();
                    session.removeAttribute(creationalName);
                }
            }
            session.removeAttribute(PER_SESSION_CREATIONAL_LIST);
            creationalList.clear();
        }

    }

    static Map<Object, Object> getCurrentFlowScopeAndUpdateSession() {
        return getCurrentFlowScopeAndUpdateSession(new FlowScopeMapHelper(FacesContext.getCurrentInstance()));

    }

    @SuppressWarnings("unchecked")
    private static Map<Object, Object> getCurrentFlowScopeAndUpdateSession(FlowScopeMapHelper mapHelper) {
        Map<String, Object> flowScopedBeanMap = mapHelper.getFlowScopedBeanMapForCurrentFlow();
        Map<Object, Object> result = null;
        if (mapHelper.isFlowExists()) {
            // atomic: flowScopedBeanMap is a ConcurrentHashMap
            result = (Map<Object, Object>) flowScopedBeanMap.computeIfAbsent(FLOW_SCOPE_MAP_KEY, key -> new ConcurrentHashMap<>());
        }
        mapHelper.updateSession();
        return result;
    }

    static void flowExited(Flow currentFlow, int depth) {
        FacesContext facesContext = FacesContext.getCurrentInstance();
        destroyFlowScope(facesContext, new FlowScopeMapHelper(facesContext, currentFlow, depth), currentFlow);
    }

    /**
     * Destroys the flow scope of the given flow at the given depth of the flow stack of the given client window, which is not the current one.
     */
    static void flowEvicted(FacesContext facesContext, String clientWindowId, Flow flow, int depth) {
        destroyFlowScope(facesContext, new FlowScopeMapHelper(facesContext, new EvictedClientWindow(clientWindowId), flow, depth), flow);
    }

    private static void destroyFlowScope(FacesContext facesContext, FlowScopeMapHelper mapHelper, Flow flow) {
        BeanManager beanManager = getCdiBeanManager(facesContext);

        Map<String, Object> flowScopedBeanMap = mapHelper.findFlowScopedBeanMap();
        Map<String, CreationalContext<?>> creationalMap = mapHelper.findFlowScopedCreationalMap();

        if (flowScopedBeanMap != null && creationalMap != null) {
            destroyBeans(beanManager, flowScopedBeanMap, creationalMap);
        }

        mapHelper.removeMaps();

        getBeanReference(beanManager, FlowCDIEventFireHelperImpl.class).fireDestroyedEvent(flow);
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    private static void destroyBeans(BeanManager beanManager, Map<String, Object> flowScopedBeanMap, Map<String, CreationalContext<?>> creationalMap) {
        for (Entry<String, Object> entry : flowScopedBeanMap.entrySet()) {
            String passivationCapableId = entry.getKey();
            if (FLOW_SCOPE_MAP_KEY.equals(passivationCapableId)) {
                continue;
            }
            Contextual owner = beanManager.getPassivationCapableBean(passivationCapableId);
            Object bean = entry.getValue();
            CreationalContext creational = creationalMap.get(passivationCapableId);

            owner.destroy(bean, creational);
        }

        flowScopedBeanMap.clear();
        creationalMap.clear();
    }

    /**
     * The client window of a flow stack which lost its room in the session, for the keys of its flow scopes.
     */
    private static final class EvictedClientWindow extends ClientWindow {

        private final String id;

        EvictedClientWindow(String id) {
            this.id = id;
        }

        @Override
        public String getId() {
            return id;
        }

        @Override
        public Map<String, String> getQueryURLParameters(FacesContext context) {
            return Collections.emptyMap();
        }

        @Override
        public void decode(FacesContext context) {
            throw new UnsupportedOperationException();
        }

    }

    static void flowEntered() {
        FacesContext facesContext = FacesContext.getCurrentInstance();
        FlowScopeMapHelper mapHelper = new FlowScopeMapHelper(facesContext);
        mapHelper.createMaps();

        getCurrentFlowScopeAndUpdateSession(mapHelper);
        getBeanReference(facesContext, FlowCDIEventFireHelperImpl.class).fireInitializedEvent(getCurrentFlow(facesContext));
    }

    @SuppressWarnings("unchecked")
    @Override
    public <T> T get(Contextual<T> contextual, CreationalContext<T> creational) {
        assertNotReleased();

        FacesContext facesContext = FacesContext.getCurrentInstance();
        FlowScopeMapHelper mapHelper = new FlowScopeMapHelper(facesContext);
        T contextualInstance = get(mapHelper, contextual);

        if (contextualInstance == null) {
            Map<String, Object> flowScopedBeanMap = mapHelper.getFlowScopedBeanMapForCurrentFlow();
            Map<String, CreationalContext<?>> creationalMap = mapHelper.getFlowScopedCreationalMapForCurrentFlow();

            String passivationCapableId = ((PassivationCapable) contextual).getId();

            synchronized (flowScopedBeanMap) {
                contextualInstance = (T) flowScopedBeanMap.get(passivationCapableId);
                if (contextualInstance == null) {

                    FlowHandler flowHandler = facesContext.getApplication().getFlowHandler();
                    if (flowHandler == null) {
                        return null;
                    }

                    FlowBeanInfo flowBeanInfo = flowIds.get(contextual);
                    if (flowBeanInfo != null && !flowHandler.isActive(facesContext, flowBeanInfo.definingDocumentId, flowBeanInfo.id)) {
                        throw new ContextNotActiveException("Request to activate bean in flow '" + flowBeanInfo + "', but that flow is not active.");
                    }

                    contextualInstance = contextual.create(creational);

                    if (contextualInstance != null) {
                        flowScopedBeanMap.put(passivationCapableId, contextualInstance);
                        creationalMap.put(passivationCapableId, creational);
                        mapHelper.updateSession();
                    }
                }
            }
        }

        return contextualInstance;
    }

    @Override
    public <T> T get(Contextual<T> contextual) {
        assertNotReleased();
        if (!(contextual instanceof PassivationCapable)) {
            throw new IllegalArgumentException("FlowScoped bean " + contextual.toString() + " must be PassivationCapable, but is not.");
        }

        return get(new FlowScopeMapHelper(FacesContext.getCurrentInstance()), contextual);
    }

    @SuppressWarnings("unchecked")
    private <T> T get(FlowScopeMapHelper mapHelper, Contextual<T> contextual) {
        assertNotReleased();
        if (!(contextual instanceof PassivationCapable)) {
            throw new IllegalArgumentException("FlowScoped bean " + contextual.toString() + " must be PassivationCapable, but is not.");
        }

        String passivationCapableId = ((PassivationCapable) contextual).getId();
        return (T) mapHelper.getFlowScopedBeanMapForCurrentFlow().get(passivationCapableId);
    }

    @Override
    public Class<? extends Annotation> getScope() {
        return FlowScoped.class;
    }

    @Override
    public boolean isActive() {
        return getCurrentFlow() != null;
    }

    void beforeShutdown(@Observes BeforeShutdown event, BeanManager beanManager) {
    }

}

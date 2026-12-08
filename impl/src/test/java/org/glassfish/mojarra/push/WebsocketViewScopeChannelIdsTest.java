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

package org.glassfish.mojarra.push;

import static java.util.Collections.emptyEnumeration;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpSession;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/**
 * The session holds the ids of the view scoped channels of a view only while that view scope lives.
 */
class WebsocketViewScopeChannelIdsTest {

    private static final String SESSION_SCOPE_CHANNEL_IDS = "org.glassfish.mojarra.push.SESSION_SCOPE_CHANNEL_IDS";

    @Test
    void endingAViewScopeRemovesItsChannelIdsFromTheSession() throws Exception {
        Set<String> sessionChannelIds = new CopyOnWriteArraySet<>(Set.of("session1", "view1", "view2"));
        HttpSession session = mock(HttpSession.class);
        when(session.getAttribute(SESSION_SCOPE_CHANNEL_IDS)).thenReturn(sessionChannelIds);
        ExternalContext externalContext = mock(ExternalContext.class);
        when(externalContext.getSession(false)).thenReturn(session);
        ServletContext servletContext = mock(ServletContext.class);
        when(servletContext.getInitParameterNames()).thenReturn(emptyEnumeration());
        when(externalContext.getContext()).thenReturn(servletContext);
        FacesContext facesContext = mock(FacesContext.class);
        when(facesContext.getExternalContext()).thenReturn(externalContext);

        WebsocketChannelManager.ViewScope viewScope = new WebsocketChannelManager.ViewScope();
        channelsOf(viewScope).putAll(Map.of("a", "view1", "b", "view2"));
        deregister(viewScope, facesContext);

        assertEquals(Set.of("session1"), sessionChannelIds);
    }

    @Test
    void endingAViewScopeWithoutFacesContextDoesNotFail() {
        assertDoesNotThrow(() -> endViewScopeWith(null));
    }

    @Test
    void endingAViewScopeWithoutSessionDoesNotFail() throws Exception {
        ExternalContext externalContext = mock(ExternalContext.class);
        FacesContext facesContext = mock(FacesContext.class);
        when(facesContext.getExternalContext()).thenReturn(externalContext);

        assertDoesNotThrow(() -> endViewScopeWith(facesContext));
        verify(externalContext).getSession(false);
    }

    private static void endViewScopeWith(FacesContext facesContext) throws Exception {
        WebsocketChannelManager.ViewScope viewScope = new WebsocketChannelManager.ViewScope();
        channelsOf(viewScope).put("a", "view1");
        deregister(viewScope, facesContext);
    }

    private static void deregister(WebsocketChannelManager.ViewScope viewScope, FacesContext facesContext) {
        try (
            MockedStatic<FacesContext> current = mockStatic(FacesContext.class);
            MockedStatic<WebsocketSessionManager> sessionManager = mockStatic(WebsocketSessionManager.class)
        ) {
            current.when(FacesContext::getCurrentInstance).thenReturn(facesContext);
            sessionManager.when(WebsocketSessionManager::getInstance).thenReturn(mock(WebsocketSessionManager.class));
            viewScope.deregisterViewScope();
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> channelsOf(WebsocketChannelManager.ViewScope viewScope) throws ReflectiveOperationException {
        Field channels = WebsocketChannelManager.ViewScope.class.getDeclaredField("viewScope");
        channels.setAccessible(true);
        return (Map<String, String>) channels.get(viewScope);
    }

}

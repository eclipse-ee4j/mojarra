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
import static org.glassfish.mojarra.config.MojarraContextParam.ENABLE_DISTRIBUTABLE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;

import jakarta.faces.context.FacesContext;
import jakarta.servlet.ServletContext;
import jakarta.servlet.http.HttpSession;

import org.glassfish.mojarra.cdi.CdiUtils;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/**
 * Registering a session scoped channel in a session which already holds channel identifiers puts that set in the session again when the application is
 * distributable, so that the container replicates it.
 */
class WebsocketChannelReplicationTest {

    private static final String SESSION_SCOPE_CHANNEL_IDS = "org.glassfish.mojarra.push.SESSION_SCOPE_CHANNEL_IDS";

    private final Set<String> channelIds = new CopyOnWriteArraySet<>(Set.of("other"));
    private final HttpSession session = mock(HttpSession.class);

    @Test
    void registeringAChannelPutsTheChannelIdsInTheSessionAgainWhenDistributable() throws Exception {
        registerSessionScopedChannel(true);

        verify(session).setAttribute(SESSION_SCOPE_CHANNEL_IDS, channelIds);
    }

    @Test
    void registeringAChannelLeavesTheSessionAttributeAloneWhenNotDistributable() throws Exception {
        registerSessionScopedChannel(false);

        verify(session, never()).setAttribute(SESSION_SCOPE_CHANNEL_IDS, channelIds);
    }

    @SuppressWarnings("try")
    private void registerSessionScopedChannel(boolean distributable) throws Exception {
        when(session.getAttribute(SESSION_SCOPE_CHANNEL_IDS)).thenReturn(channelIds);
        ServletContext servletContext = mock(ServletContext.class);
        when(servletContext.getInitParameterNames()).thenReturn(emptyEnumeration());
        when(servletContext.getInitParameter(any())).thenReturn(null);
        when(servletContext.getInitParameter(ENABLE_DISTRIBUTABLE.getName())).thenReturn(String.valueOf(distributable));
        FacesContext context = mock(FacesContext.class, RETURNS_DEEP_STUBS);
        when(context.getApplication().getViewHandler().getWebsocketURL(context, "channel")).thenReturn("/push/channel");
        when(context.getExternalContext().getSession(true)).thenReturn(session);
        when(context.getExternalContext().getContext()).thenReturn(servletContext);

        WebsocketChannelManager channelManager = new WebsocketChannelManager();
        Field socketSessions = WebsocketChannelManager.class.getDeclaredField("socketSessions");
        socketSessions.setAccessible(true);
        socketSessions.set(channelManager, mock(WebsocketSessionManager.class));

        try (MockedStatic<CdiUtils> cdiUtils = mockStatic(CdiUtils.class)) {
            channelManager.register(context, "channel", "session", null);
        }

        assertEquals(2, channelIds.size());
    }

}

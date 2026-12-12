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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.EOFException;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import jakarta.faces.context.FacesContext;
import jakarta.websocket.CloseReason;
import jakarta.websocket.CloseReason.CloseCodes;
import jakarta.websocket.Session;

import org.glassfish.mojarra.util.Util;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/**
 * A web socket connects only under the channel its channel identifier was registered for, and an abrupt disconnect by the client is no error of the server.
 */
class WebsocketEndpointChannelTest {

    @Test
    void channelIdentifierIsRejectedUnderAnotherChannel() {
        WebsocketSessionManager sessionManager = new WebsocketSessionManager();
        sessionManager.register("channel", "id1");

        assertFalse(sessionManager.add(session("other", "id1"), 1));
    }

    @Test
    @SuppressWarnings("try")
    void channelIdentifierIsAcceptedUnderItsChannel() throws Exception {
        WebsocketSessionManager sessionManager = new WebsocketSessionManager();
        Field socketUsers = WebsocketSessionManager.class.getDeclaredField("socketUsers");
        socketUsers.setAccessible(true);
        socketUsers.set(sessionManager, mock(WebsocketUserManager.class));
        sessionManager.register("channel", "id1");

        try (
            MockedStatic<FacesContext> currentInstance = mockStatic(FacesContext.class);
            MockedStatic<Util> util = mockStatic(Util.class, RETURNS_DEEP_STUBS)
        ) {
            assertTrue(sessionManager.add(session("channel", "id1"), 1));
        }
    }

    @Test
    void abruptDisconnectIsLoggedAtFine() {
        assertEquals(Level.FINE, levelLoggedOnCloseAfter(new EOFException()));
    }

    @Test
    void otherErrorIsLoggedAtSevere() {
        assertEquals(Level.SEVERE, levelLoggedOnCloseAfter(new IOException()));
    }

    private static Session session(String channel, String channelId) {
        Session session = mock(Session.class);
        when(session.getPathParameters()).thenReturn(Map.of(WebsocketEndpoint.PARAM_CHANNEL, channel));
        when(session.getQueryString()).thenReturn(channelId);
        when(session.getUserProperties()).thenReturn(new HashMap<>());
        return session;
    }

    private static Level levelLoggedOnCloseAfter(Throwable throwable) {
        Session session = session("channel", "id1");
        when(session.isOpen()).thenReturn(true);
        WebsocketEndpoint endpoint = new WebsocketEndpoint();
        endpoint.onError(session, throwable);

        Logger logger = Logger.getLogger(WebsocketEndpoint.class.getName());
        List<LogRecord> records = new ArrayList<>();
        Handler handler = new Handler() {

            @Override
            public void publish(LogRecord record) {
                records.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }

        };
        Level originalLevel = logger.getLevel();
        logger.setLevel(Level.ALL);
        logger.addHandler(handler);

        try (MockedStatic<WebsocketSessionManager> sessionManager = mockStatic(WebsocketSessionManager.class)) {
            sessionManager.when(WebsocketSessionManager::getInstance).thenReturn(mock(WebsocketSessionManager.class));
            endpoint.onClose(session, new CloseReason(CloseCodes.CLOSED_ABNORMALLY, null));
        }
        finally {
            logger.removeHandler(handler);
            logger.setLevel(originalLevel);
        }

        assertEquals(1, records.size());
        return records.get(0).getLevel();
    }

}

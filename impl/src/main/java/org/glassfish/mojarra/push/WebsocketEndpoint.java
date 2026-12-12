/*
 * Copyright (c) 2021 Contributors to the Eclipse Foundation.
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

package org.glassfish.mojarra.push;

import static jakarta.faces.push.PushContext.URI_PREFIX;
import static jakarta.websocket.CloseReason.CloseCodes.GOING_AWAY;
import static jakarta.websocket.CloseReason.CloseCodes.VIOLATED_POLICY;

import java.io.EOFException;
import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

import jakarta.faces.push.Push;
import jakarta.servlet.http.HttpSession;
import jakarta.websocket.CloseReason;
import jakarta.websocket.Endpoint;
import jakarta.websocket.EndpointConfig;
import jakarta.websocket.HandshakeResponse;
import jakarta.websocket.Session;
import jakarta.websocket.server.HandshakeRequest;
import jakarta.websocket.server.ServerEndpointConfig;

/**
 * <p class="changed_added_2_3">
 * This web socket server endpoint handles web socket requests coming from <code>&lt;f:websocket&gt;</code>.
 *
 * @author Bauke Scholtz
 * @see Push
 * @since 2.3
 */
public class WebsocketEndpoint extends Endpoint {

    // Constants ------------------------------------------------------------------------------------------------------

    /** The URI path parameter name of the web socket channel. */
    static final String PARAM_CHANNEL = "channel";

    /** The context-relative URI template where the web socket endpoint should listen on. */
    public static final String URI_TEMPLATE = URI_PREFIX + "/{" + PARAM_CHANNEL + "}";

    /** The endpoint config user property name holding the maximum idle timeout in milliseconds as a {@link Long}. */
    public static final String USER_PROPERTY_IDLE_TIMEOUT = "org.glassfish.mojarra.push.IDLE_TIMEOUT";

    /** The endpoint config user property name holding the maximum number of concurrent sessions per channel as an {@link Integer}. */
    public static final String USER_PROPERTY_MAX_SESSIONS_PER_CHANNEL = "org.glassfish.mojarra.push.MAX_SESSIONS_PER_CHANNEL";

    private static final Logger logger = Logger.getLogger(WebsocketEndpoint.class.getName());
    private static final CloseReason REASON_UNKNOWN_CHANNEL = new CloseReason(VIOLATED_POLICY, "Unknown channel");
    private static final String ERROR_EXCEPTION = "WebsocketEndpoint: An exception occurred during processing web socket request.";

    // Actions --------------------------------------------------------------------------------------------------------

    /**
     * Add given web socket session to the <code>WebocketSessionManager</code>. If web socket session is not accepted (i.e. the channel identifier is unknown or
     * the channel has already reached its maximum number of concurrent sessions), then immediately close with reason <code>VIOLATED_POLICY</code> (close code
     * 1008).
     *
     * @param session The opened web socket session.
     * @param config The endpoint configuration.
     */
    @Override
    public void onOpen(Session session, EndpointConfig config) {
        if (WebsocketSessionManager.getInstance().add(session, getMaxSessionsPerChannel(config))) { // @Inject in Endpoint doesn't work in Tomcat+Weld/OWB.
            session.setMaxIdleTimeout(getIdleTimeout(config));
        }
        else {
            try {
                session.close(REASON_UNKNOWN_CHANNEL);
            }
            catch (IOException e) {
                onError(session, e);
            }
        }
    }

    /**
     * Delegate exception to onClose.
     *
     * @param session The errored web socket session.
     * @param throwable The cause.
     */
    @Override
    public void onError(Session session, Throwable throwable) {
        if (session.isOpen()) {
            session.getUserProperties().put(Throwable.class.getName(), throwable);
        }
    }

    /**
     * Remove given web socket session from the {@link WebsocketSessionManager}. If there is any exception from onError which was not caused by GOING_AWAY, then
     * log it: an {@link EOFException}, which is how the container reports a client which abruptly disconnected, at FINE and any other exception at SEVERE.
     * Tomcat &lt;= 8.0.30 is known to throw an unnecessary exception when client abruptly disconnects, see also
     * <a href="https://bz.apache.org/bugzilla/show_bug.cgi?id=57489">issue 57489</a>.
     *
     * @param session The closed web socket session.
     * @param reason The close reason.
     */
    @Override
    public void onClose(Session session, CloseReason reason) {
        WebsocketSessionManager.getInstance().remove(session, reason); // @Inject in Endpoint doesn't work in Tomcat+Weld/OWB and CDI.current() during WS close
                                                                       // doesn't work in WildFly.

        Throwable throwable = (Throwable) session.getUserProperties().remove(Throwable.class.getName());

        if (throwable != null && reason.getCloseCode() != GOING_AWAY) {
            logger.log(throwable instanceof EOFException ? Level.FINE : Level.SEVERE, ERROR_EXCEPTION, throwable);
        }
    }

    // Helpers --------------------------------------------------------------------------------------------------------

    private static long getIdleTimeout(EndpointConfig config) {
        Object idleTimeout = config.getUserProperties().get(USER_PROPERTY_IDLE_TIMEOUT);
        return idleTimeout instanceof Long ? (Long) idleTimeout : 0;
    }

    private static int getMaxSessionsPerChannel(EndpointConfig config) {
        Object maxSessionsPerChannel = config.getUserProperties().get(USER_PROPERTY_MAX_SESSIONS_PER_CHANNEL);
        return maxSessionsPerChannel instanceof Integer ? (Integer) maxSessionsPerChannel : Integer.MAX_VALUE;
    }

    // Nested classes -------------------------------------------------------------------------------------------------

    /**
     * This handshake configurator enforces that a session or view scoped channel can only be connected to by the HTTP session which registered it. Application
     * scoped channels are by design not bound to any HTTP session.
     *
     * @author Bauke Scholtz
     * @see WebsocketChannelManager
     */
    public static class Configurator extends ServerEndpointConfig.Configurator {

        private static final String ERROR_UNAUTHORIZED_CHANNEL = "f:websocket channel is not registered in the current HTTP session.";

        @Override
        public void modifyHandshake(ServerEndpointConfig config, HandshakeRequest request, HandshakeResponse response) {
            String channelId = request.getQueryString();

            if (
                !WebsocketChannelManager.isApplicationScopedChannelId(channelId)
                    && !WebsocketChannelManager.isChannelIdRegisteredInSession((HttpSession) request.getHttpSession(), channelId)
            ) {
                throw new IllegalStateException(ERROR_UNAUTHORIZED_CHANNEL);
            }
        }

    }

}

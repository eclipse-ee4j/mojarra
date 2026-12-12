/*
 * Copyright (c) 2021, 2026 Contributors to the Eclipse Foundation.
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

import static jakarta.websocket.CloseReason.CloseCodes.NORMAL_CLOSURE;
import static java.lang.String.format;
import static java.util.Collections.emptySet;
import static java.util.logging.Level.WARNING;
import static org.glassfish.mojarra.cdi.CdiUtils.getBeanReference;
import static org.glassfish.mojarra.push.WebsocketEndpoint.PARAM_CHANNEL;

import java.io.IOException;
import java.io.Serializable;
import java.util.Collection;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.logging.Logger;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.util.AnnotationLiteral;
import jakarta.faces.context.FacesContext;
import jakarta.faces.event.WebsocketEvent;
import jakarta.faces.event.WebsocketEvent.Closed;
import jakarta.faces.event.WebsocketEvent.Opened;
import jakarta.faces.push.Push;
import jakarta.inject.Inject;
import jakarta.websocket.CloseReason;
import jakarta.websocket.Session;

import org.glassfish.mojarra.util.Util;

/**
 * <p class="changed_added_2_3">
 * This web socket session manager holds all web socket sessions by their channel identifier.
 *
 * @author Bauke Scholtz
 * @see Push
 * @since 2.3
 */
@ApplicationScoped
public class WebsocketSessionManager {

    // Constants ------------------------------------------------------------------------------------------------------

    private static final Logger logger = Logger.getLogger(WebsocketSessionManager.class.getName());

    private static final CloseReason REASON_EXPIRED = new CloseReason(NORMAL_CLOSURE, "Expired");
    private static final AnnotationLiteral<Opened> SESSION_OPENED = new AnnotationLiteral<Opened>() {

        private static final long serialVersionUID = 1L;

    };
    private static final AnnotationLiteral<Closed> SESSION_CLOSED = new AnnotationLiteral<Closed>() {

        private static final long serialVersionUID = 1L;

    };

    private static final long TOMCAT_WEB_SOCKET_RETRY_TIMEOUT = 10; // Milliseconds.
    private static final long TOMCAT_WEB_SOCKET_MAX_RETRIES = 100; // So, that's retrying for about 1 second.
    private static final String WARNING_TOMCAT_WEB_SOCKET_BOMBED = "Tomcat cannot handle concurrent push messages."
        + " A push message has been sent only after %s retries of " + TOMCAT_WEB_SOCKET_RETRY_TIMEOUT + "ms apart."
        + " Consider rate limiting sending push messages. For example, once every 500ms.";
    private static final String ERROR_TOMCAT_WEB_SOCKET_BOMBED = "Tomcat cannot handle concurrent push messages."
        + " A push message could NOT be sent after %s retries of " + TOMCAT_WEB_SOCKET_RETRY_TIMEOUT + "ms apart."
        + " Consider rate limiting sending push messages. For example, once every 500ms.";

    // Properties -----------------------------------------------------------------------------------------------------

    private final ConcurrentMap<String, Collection<Session>> socketSessions = new ConcurrentHashMap<>();
    private final ConcurrentMap<String, String> socketChannels = new ConcurrentHashMap<>();

    @Inject
    private WebsocketUserManager socketUsers;

    // Actions --------------------------------------------------------------------------------------------------------

    /**
     * Register given channel identifier of given channel.
     *
     * @param channel The channel name.
     * @param channelId The channel identifier to register.
     */
    protected void register(String channel, String channelId) {
        if (!socketSessions.containsKey(channelId)) {
            socketSessions.putIfAbsent(channelId, new ConcurrentLinkedQueue<Session>());
        }

        socketChannels.putIfAbsent(channelId, channel);
    }

    /**
     * Register given channel identifiers.
     *
     * @param channels The channel identifiers to register, mapped by their channel name.
     */
    protected void register(Map<String, String> channels) {
        for (Map.Entry<String, String> entry : channels.entrySet()) {
            register(entry.getKey(), entry.getValue());
        }
    }

    /**
     * On open, add given web socket session to the mapping associated with its channel identifier and returns <code>true</code> if it's accepted (i.e. the
     * channel identifier is known for the channel name, the channel has not yet reached the given maximum number of concurrent sessions, and the same session
     * hasn't been added before), otherwise <code>false</code>.
     *
     * @param session The opened web socket session.
     * @param maxSessionsPerChannel The maximum number of concurrent web socket sessions allowed per channel.
     * @return <code>true</code> if given web socket session is accepted and is new, otherwise <code>false</code>.
     */
    protected boolean add(Session session, int maxSessionsPerChannel) {
        String channelId = getChannelId(session);
        Collection<Session> sessions = socketSessions.get(channelId);

        if (
            sessions != null && getChannel(session).equals(socketChannels.get(channelId))
                && !isChannelFull(sessions, maxSessionsPerChannel) && sessions.add(session)
        ) {
            Serializable user = socketUsers.getUser(getChannel(session), channelId);

            if (user != null) {
                session.getUserProperties().put("user", user);
            }

            fireEvent(session, null, SESSION_OPENED);
            return true;
        }

        return false;
    }

    /**
     * Encode the given message object as JSON and send it to all open web socket sessions associated with given web socket channel identifier.
     *
     * @param channelId The web socket channel identifier.
     * @param message The push message string.
     * @return The results of the send operation. If it returns an empty set, then there was no open session associated with given channel identifier. The
     * returned futures will return <code>null</code> on {@link Future#get()} if the message was successfully delivered and otherwise throw
     * {@link ExecutionException}.
     */
    protected Set<Future<Void>> send(String channelId, String message) {
        Collection<Session> sessions = channelId != null ? socketSessions.get(channelId) : null;

        if (sessions != null && !sessions.isEmpty()) {
            Set<Future<Void>> results = new HashSet<>(sessions.size());

            for (Session session : sessions) {
                if (session.isOpen()) {
                    results.add(send(session, message, true));
                }
            }

            return results;
        }

        return emptySet();
    }

    private Future<Void> send(Session session, String text, boolean retrySendTomcatWebSocket) {
        try {
            return session.getAsyncRemote().sendText(text);
        }
        catch (IllegalStateException e) {
            // Awkward workaround for Tomcat not willing to queue/synchronize asyncRemote().
            // https://bz.apache.org/bugzilla/show_bug.cgi?id=56026
            if (session.getClass().getName().startsWith("org.apache.tomcat.websocket.") && e.getMessage().contains("[TEXT_FULL_WRITING]")) {
                if (retrySendTomcatWebSocket) {
                    return CompletableFuture.supplyAsync(() -> retrySendTomcatWebSocket(session, text));
                }
                else {
                    return null;
                }
            }
            else {
                throw e;
            }
        }
    }

    private Void retrySendTomcatWebSocket(Session session, String text) {
        int retries = 0;
        Exception cause = null;

        while (++retries < TOMCAT_WEB_SOCKET_MAX_RETRIES) {
            try {
                Thread.sleep(TOMCAT_WEB_SOCKET_RETRY_TIMEOUT);

                if (!session.isOpen()) {
                    cause = new IllegalStateException("Too bad, session is now closed");
                    break;
                }

                Future<Void> result = send(session, text, false);

                if (result == null) {
                    continue;
                }

                if (logger.isLoggable(WARNING)) {
                    logger.log(WARNING, format(WARNING_TOMCAT_WEB_SOCKET_BOMBED, retries));
                }

                return result.get();
            }
            catch (InterruptedException | ExecutionException e) {
                Thread.currentThread().interrupt();
                cause = e;
                break;
            }
        }

        throw new UnsupportedOperationException(format(ERROR_TOMCAT_WEB_SOCKET_BOMBED, retries), cause);
    }

    /**
     * On close, remove given web socket session from the mapping.
     *
     * @param session The closed web socket session.
     * @param reason The close reason.
     */
    protected void remove(Session session, CloseReason reason) {
        Collection<Session> sessions = socketSessions.get(getChannelId(session));

        if (sessions != null && sessions.remove(session)) {
            fireEvent(session, reason, SESSION_CLOSED);
        }
    }

    /**
     * Deregister given channel identifiers and explicitly close all open web socket sessions associated with it.
     *
     * @param channelIds The channel identifiers to deregister.
     */
    protected void deregister(Iterable<String> channelIds) {
        for (String channelId : channelIds) {
            Collection<Session> sessions = socketSessions.remove(channelId);
            socketChannels.remove(channelId);

            if (sessions != null) {
                for (Session session : sessions) {
                    if (session.isOpen()) {
                        try {
                            session.close(REASON_EXPIRED);
                        }
                        catch (IOException ignore) {
                            continue;
                        }
                    }
                }
            }
        }
    }

    // Internal -------------------------------------------------------------------------------------------------------

    private static volatile WebsocketSessionManager instance;

    /**
     * Internal usage only. Awkward workaround for it being unavailable via @Inject in endpoint in Tomcat+Weld/OWB. The instance is refreshed on every
     * successful CDI lookup so that hot-redeploys are picked up automatically. When CDI is unavailable (e.g. during {@code WebsocketEndpoint#onClose()} in
     * WildFly), the last cached instance is returned.
     */
    static WebsocketSessionManager getInstance() {
        try {
            var current = getBeanReference(WebsocketSessionManager.class);

            if (current != null) {
                instance = current;
            }
        }
        catch (Exception ignore) {
            // CDI unavailable (e.g. during onClose in WildFly), fall back to last cached instance.
        }

        return instance;
    }

    // Helpers --------------------------------------------------------------------------------------------------------

    private static boolean isChannelFull(Collection<Session> sessions, int maxSessionsPerChannel) {
        return maxSessionsPerChannel != Integer.MAX_VALUE && sessions.size() >= maxSessionsPerChannel; // Size check is skipped when unbounded because it is
                                                                                                       // O(n) on the underlying queue.
    }

    private static String getChannel(Session session) {
        return session.getPathParameters().get(PARAM_CHANNEL);
    }

    private static String getChannelId(Session session) {
        return session.getQueryString();
    }

    private static void fireEvent(Session session, CloseReason reason, AnnotationLiteral<?> qualifier) {
        Serializable user = (Serializable) session.getUserProperties().get("user");
        Util.getCdiBeanManager(FacesContext.getCurrentInstance()).getEvent().select(WebsocketEvent.class, qualifier)
            .fire(new WebsocketEvent(getChannel(session), user, reason != null ? reason.getCloseCode() : null));
    }

}

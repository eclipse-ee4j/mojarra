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

package org.glassfish.mojarra.lifecycle;

import static jakarta.faces.render.ResponseStateManager.NON_POSTBACK_VIEW_TOKEN_PARAM;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.LogRecord;

import jakarta.faces.application.ProtectedViewException;
import jakarta.faces.application.ViewHandler;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.render.RenderKit;
import jakarta.faces.render.ResponseStateManager;

import org.glassfish.mojarra.junit.LogRecords;
import org.glassfish.mojarra.util.FacesLogger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * A protected view is only displayed to a request which carries the token of the session, and whose <code>Referer</code> and <code>Origin</code> headers, when
 * present, point into the current web application. Jakarta Faces, section "View Protection".
 */
class RestoreViewPhaseProtectedViewTest {

    private static final String VIEW_ID = "/protected.xhtml";
    private static final String TOKEN = "session-token";

    @ParameterizedTest
    @CsvSource(
        {
            "/app, http://localhost:8080/app/page.xhtml, true",
            "/app, /app/page.xhtml, true",
            "'', http://localhost:8080/page.xhtml, true",
            "/app, http://localhost:8080/application/page.xhtml, false",
            "/app, http://localhost:8080/other/app/page.xhtml, false",
            "/app, http://localhost:8080/app, true",
            "/app, http://LOCALHOST:8080/app/page.xhtml, true",
            "/app, http://localhost:8080/app/../other/page.xhtml, false",
            "/app, http://localhost:8080/app/%2e%2e/other/page.xhtml, false",
            "/app, http://localhost:8080/app/%2E%2E/other/page.xhtml, false",
            "/app, http://localhost:8080/app/..%2fother/page.xhtml, false",
            "/app, http://user@localhost:8080/app/page.xhtml, false",
            "/app, http://evil.example:8080/app/page.xhtml, false",
            "/app, http://localhost:9090/app/page.xhtml, false",
            "'', http://evil.example:8080/protected.xhtml, false",
        }
    )
    void refererMustPointIntoTheWebapp(String contextPath, String referer, boolean expected) throws Exception {
        assertEquals(expected, RestoreViewPhase.refererOriginatesInWebapp(externalContext("localhost", 8080, contextPath), referer));
    }

    /**
     * A proxy which terminates TLS presents the request on another default port than the one the client used.
     */
    @ParameterizedTest
    @CsvSource(
        {
            "80, https://localhost/app/page.xhtml, true",
            "443, http://localhost/app/page.xhtml, true",
            "8080, http://localhost/app/page.xhtml, false",
        }
    )
    void aRefererWithoutPortMatchesEitherDefaultPort(int port, String referer, boolean expected) throws Exception {
        assertEquals(expected, RestoreViewPhase.refererOriginatesInWebapp(externalContext("localhost", port, "/app"), referer));
    }

    /**
     * A host name with an underscore is no valid server name, so it is compared as the authority of the header.
     */
    @ParameterizedTest
    @CsvSource(
        {
            "http://my_host:8080/app/page.xhtml, true",
            "/app/page.xhtml, true",
            "http://MY_HOST:8080/app/page.xhtml, true",
            "http://my_host.evil.example:8080/app/page.xhtml, false",
            "http://other_host:8080/app/page.xhtml, false",
            "http://my_host:9090/app/page.xhtml, false",
            "http://user@my_host:8080/app/page.xhtml, false",
        }
    )
    void aRefererAtAHostWithAnUnderscoreMustBeThatHost(String referer, boolean expected) throws Exception {
        assertEquals(expected, RestoreViewPhase.refererOriginatesInWebapp(externalContext("my_host", 8080, "/app"), referer));
    }

    @ParameterizedTest
    @CsvSource(
        {
            "http://localhost:8080, true",
            "http://LocalHost:8080, true",
            "http://evil.example:8080, false",
            "http://localhost:9090, false",
            "null, false",
        }
    )
    void originMustBeTheHostAndPortOfTheRequest(String origin, boolean expected) throws Exception {
        assertEquals(expected, RestoreViewPhase.originOriginatesInWebapp(externalContext("localhost", 8080, "/app"), origin));
    }

    /**
     * The container may give an IPv6 server name with or without its brackets, and a URI always has them.
     */
    @ParameterizedTest
    @CsvSource(
        {
            "::1, http://[::1]:8080/app/page.xhtml, true",
            "[::1], http://[::1]:8080/app/page.xhtml, true",
            "::1, /app/page.xhtml, true",
            "[::1], /app/page.xhtml, true",
            "::1, http://[::2]:8080/app/page.xhtml, false",
        }
    )
    void aRefererAtAnIpv6AddressMustBeThatAddress(String serverName, String referer, boolean expected) throws Exception {
        assertEquals(expected, RestoreViewPhase.refererOriginatesInWebapp(externalContext(serverName, 8080, "/app"), referer));
    }

    @Test
    void originAtAHostWithAnUnderscoreMustBeThatHost() throws Exception {
        assertTrue(RestoreViewPhase.originOriginatesInWebapp(externalContext("my_host", 8080, "/app"), "http://my_host:8080"));
        assertFalse(RestoreViewPhase.originOriginatesInWebapp(externalContext("my_host", 8080, "/app"), "http://other_host:8080"));
    }

    @Test
    void aWrongTokenIsRejectedWithoutLoggingEitherToken() {
        FacesContext context = facesContext(Map.of(NON_POSTBACK_VIEW_TOKEN_PARAM, "client-token"), Map.of());

        List<LogRecord> records = LogRecords.capture(
            FacesLogger.LIFECYCLE.getLogger(), Level.ALL,
            () -> assertThrows(ProtectedViewException.class, () -> new RestoreViewPhase().maybeTakeProtectedViewAction(context, viewHandler(), VIEW_ID))
        );

        assertFalse(records.isEmpty());
        for (LogRecord record : records) {
            String logged = record.getMessage() + " " + List.of(record.getParameters() != null ? record.getParameters() : new Object[0]);
            assertFalse(logged.contains(TOKEN), logged);
            assertFalse(logged.contains("client-token"), logged);
        }
    }

    @Test
    void aTokenIsRejectedWhenTheSessionHasNone() {
        FacesContext context = facesContext(null, Map.of(NON_POSTBACK_VIEW_TOKEN_PARAM, TOKEN), Map.of());

        assertThrows(ProtectedViewException.class, () -> new RestoreViewPhase().maybeTakeProtectedViewAction(context, viewHandler(), VIEW_ID));
    }

    @Test
    void aForeignRefererIsRejected() {
        FacesContext context = facesContext(Map.of(NON_POSTBACK_VIEW_TOKEN_PARAM, TOKEN), Map.of("Referer", "http://evil.example/protected.xhtml"));

        assertThrows(ProtectedViewException.class, () -> new RestoreViewPhase().maybeTakeProtectedViewAction(context, viewHandler(), VIEW_ID));
    }

    @Test
    void aRefererWithinTheWebappIsAccepted() {
        FacesContext context = facesContext(Map.of(NON_POSTBACK_VIEW_TOKEN_PARAM, TOKEN), Map.of("Referer", "http://localhost:8080/app/page.xhtml"));

        assertDoesNotThrow(() -> new RestoreViewPhase().maybeTakeProtectedViewAction(context, viewHandler(), VIEW_ID));
    }

    @Test
    void aForeignOriginIsRejected() {
        FacesContext context = facesContext(Map.of(NON_POSTBACK_VIEW_TOKEN_PARAM, TOKEN), Map.of("Origin", "http://evil.example:8080"));

        assertThrows(ProtectedViewException.class, () -> new RestoreViewPhase().maybeTakeProtectedViewAction(context, viewHandler(), VIEW_ID));
    }

    @Test
    void anOriginOfTheRequestIsAccepted() {
        FacesContext context = facesContext(Map.of(NON_POSTBACK_VIEW_TOKEN_PARAM, TOKEN), Map.of("Origin", "http://localhost:8080"));

        assertDoesNotThrow(() -> new RestoreViewPhase().maybeTakeProtectedViewAction(context, viewHandler(), VIEW_ID));
    }

    private static ViewHandler viewHandler() {
        ViewHandler viewHandler = mock(ViewHandler.class);
        when(viewHandler.getProtectedViewsUnmodifiable()).thenReturn(Set.of(VIEW_ID));
        when(viewHandler.calculateRenderKitId(any())).thenReturn("HTML_BASIC");
        return viewHandler;
    }

    private static FacesContext facesContext(Map<String, String> parameters, Map<String, String> headers) {
        return facesContext(TOKEN, parameters, headers);
    }

    private static FacesContext facesContext(String sessionToken, Map<String, String> parameters, Map<String, String> headers) {
        ExternalContext externalContext = externalContext("localhost", 8080, "/app");
        when(externalContext.getRequestParameterMap()).thenReturn(parameters);
        when(externalContext.getRequestHeaderMap()).thenReturn(headers);

        ResponseStateManager responseStateManager = mock(ResponseStateManager.class);
        when(responseStateManager.getCryptographicallyStrongTokenFromSession(any())).thenReturn(sessionToken);
        RenderKit renderKit = mock(RenderKit.class);
        when(renderKit.getResponseStateManager()).thenReturn(responseStateManager);

        FacesContext context = mock(FacesContext.class);
        when(context.getExternalContext()).thenReturn(externalContext);
        when(context.getRenderKit()).thenReturn(renderKit);
        return context;
    }

    private static ExternalContext externalContext(String serverName, int port, String contextPath) {
        ExternalContext externalContext = mock(ExternalContext.class);
        when(externalContext.getRequestScheme()).thenReturn("http");
        when(externalContext.getRequestServerName()).thenReturn(serverName);
        when(externalContext.getRequestServerPort()).thenReturn(port);
        when(externalContext.getApplicationContextPath()).thenReturn(contextPath);
        return externalContext;
    }

}

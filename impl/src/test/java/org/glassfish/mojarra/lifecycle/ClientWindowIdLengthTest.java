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

import static org.glassfish.mojarra.lifecycle.ClientWindowImpl.MAX_REQUEST_ID_LENGTH;
import static org.glassfish.mojarra.renderkit.RenderKitUtils.PredefinedPostbackParameter.CLIENT_WINDOW_PARAM;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.HashMap;
import java.util.Map;

import jakarta.faces.component.UIViewRoot;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.render.ResponseStateManager;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A client window id from the request is taken over only up to {@link ClientWindowImpl#MAX_REQUEST_ID_LENGTH} characters. A longer id is replaced by a new one,
 * as when the request has none.
 */
class ClientWindowIdLengthTest {

    private static final String LONGEST_ID = "w".repeat(MAX_REQUEST_ID_LENGTH);
    private static final String OVERLONG_ID = "w".repeat(MAX_REQUEST_ID_LENGTH + 1);

    private final Map<String, String> requestParameters = new HashMap<>();
    private FacesContext context;

    @BeforeEach
    void setUp() {
        ExternalContext externalContext = mock(ExternalContext.class);
        when(externalContext.getRequestParameterMap()).thenReturn(requestParameters);
        when(externalContext.getSessionMap()).thenReturn(new HashMap<>());
        when(externalContext.getSession(true)).thenReturn(new Object());
        UIViewRoot viewRoot = mock(UIViewRoot.class);
        when(viewRoot.getContainerClientId(any())).thenReturn("");
        context = mock(FacesContext.class);
        when(context.getExternalContext()).thenReturn(externalContext);
        when(context.getAttributes()).thenReturn(new HashMap<>());
        when(context.getViewRoot()).thenReturn(viewRoot);
        when(context.getNamingContainerSeparatorChar()).thenReturn(':');
    }

    @Test
    void urlParameterUpToTheLimitIsTakenOver() {
        requestParameters.put(ResponseStateManager.CLIENT_WINDOW_URL_PARAM, LONGEST_ID);

        assertEquals(LONGEST_ID, decode());
    }

    @Test
    void overlongUrlParameterIsReplaced() {
        requestParameters.put(ResponseStateManager.CLIENT_WINDOW_URL_PARAM, OVERLONG_ID);

        assertNotEquals(OVERLONG_ID, decode());
    }

    @Test
    void overlongHiddenFieldIsReplaced() {
        requestParameters.put(CLIENT_WINDOW_PARAM.getName(context), OVERLONG_ID);

        assertNotEquals(OVERLONG_ID, decode());
    }

    private String decode() {
        ClientWindowImpl clientWindow = new ClientWindowImpl();
        clientWindow.decode(context);
        return clientWindow.getId();
    }

}

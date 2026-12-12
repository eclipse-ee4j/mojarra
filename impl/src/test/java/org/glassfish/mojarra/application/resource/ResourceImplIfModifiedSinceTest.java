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
package org.glassfish.mojarra.application.resource;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.Map;

import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.Test;

/**
 * An <code>If-Modified-Since</code> request header which the container cannot parse as a date is treated as absent, so the resource is sent in full.
 */
class ResourceImplIfModifiedSinceTest {

    private static final String IF_MODIFIED_SINCE = "If-Modified-Since";
    private static final long LAST_MODIFIED = 1_000_000L;

    @Test
    void unparsableHeaderMeansTheUserAgentNeedsAnUpdate() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getDateHeader(IF_MODIFIED_SINCE)).thenThrow(new IllegalArgumentException("garbage"));

        assertTrue(resource().userAgentNeedsUpdate(facesContext(request, "garbage")));
    }

    @Test
    void parsableHeaderNotBeforeTheLastModificationMeansNoUpdate() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getDateHeader(IF_MODIFIED_SINCE)).thenReturn(LAST_MODIFIED);

        assertFalse(resource().userAgentNeedsUpdate(facesContext(request, "Thu, 01 Jan 1970 00:16:40 GMT")));
    }

    private static ResourceImpl resource() {
        ClientResourceInfo info = mock(ClientResourceInfo.class);
        when(info.getName()).thenReturn("faces.js");
        when(info.getLastModified(any())).thenReturn(LAST_MODIFIED);
        return new ResourceImpl(info, "text/javascript", 0, 0);
    }

    private static FacesContext facesContext(HttpServletRequest request, String header) {
        ExternalContext externalContext = mock(ExternalContext.class);
        when(externalContext.getRequest()).thenReturn(request);
        when(externalContext.getRequestHeaderMap()).thenReturn(Map.of(IF_MODIFIED_SINCE, header));
        FacesContext facesContext = mock(FacesContext.class);
        when(facesContext.getExternalContext()).thenReturn(externalContext);
        return facesContext;
    }

}

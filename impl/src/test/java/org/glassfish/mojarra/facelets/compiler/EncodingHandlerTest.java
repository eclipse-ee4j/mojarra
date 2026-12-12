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
package org.glassfish.mojarra.facelets.compiler;

import static org.glassfish.mojarra.RIConstants.CHAR_ENCODING;
import static org.glassfish.mojarra.RIConstants.FACELETS_ENCODING_KEY;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.view.facelets.FaceletContext;

import org.junit.jupiter.api.Test;

/**
 * A compiled facelet is shared by all requests, so the encoding it puts in the faces context is the character encoding of the request which applies it if it is
 * supported, or else UTF-8, unless an encoding is already set there, such as by {@code <f:view encoding>}.
 */
class EncodingHandlerTest {

    private final EncodingHandler handler = new EncodingHandler((ctx, parent) -> {
    }, mock(CompilationMessageHolder.class), false, 1);

    @Test
    void eachRequestGetsItsOwnEncoding() throws IOException {
        assertEquals("UTF-16LE", apply("UTF-16LE", null));
        assertEquals("ISO-8859-1", apply("ISO-8859-1", null));
    }

    @Test
    void requestWithoutEncodingGetsUtf8() throws IOException {
        apply("UTF-16LE", null);

        assertEquals(CHAR_ENCODING, apply(null, null));
    }

    @Test
    void unsupportedRequestEncodingGetsUtf8() throws IOException {
        assertEquals(CHAR_ENCODING, apply("bogus", null));
        assertEquals(CHAR_ENCODING, apply("not a charset", null));
    }

    @Test
    void encodingAlreadySetIsKept() throws IOException {
        assertEquals("ISO-8859-1", apply("UTF-16LE", "ISO-8859-1"));
    }

    private String apply(String requestEncoding, String presetEncoding) throws IOException {
        Map<Object, Object> attributes = new HashMap<>();
        if (presetEncoding != null) {
            attributes.put(FACELETS_ENCODING_KEY, presetEncoding);
        }
        ExternalContext externalContext = mock(ExternalContext.class);
        when(externalContext.getRequestCharacterEncoding()).thenReturn(requestEncoding);
        FacesContext facesContext = mock(FacesContext.class);
        when(facesContext.getExternalContext()).thenReturn(externalContext);
        when(facesContext.getAttributes()).thenReturn(attributes);
        FaceletContext faceletContext = mock(FaceletContext.class);
        when(faceletContext.getFacesContext()).thenReturn(facesContext);

        handler.apply(faceletContext, null);

        return (String) attributes.get(FACELETS_ENCODING_KEY);
    }

}

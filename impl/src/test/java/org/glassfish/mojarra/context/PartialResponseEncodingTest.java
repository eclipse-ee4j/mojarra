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
package org.glassfish.mojarra.context;

import static org.glassfish.mojarra.RIConstants.CHAR_ENCODING;
import static org.glassfish.mojarra.RIConstants.FACELETS_ENCODING_KEY;
import static org.glassfish.mojarra.RIConstants.TEXT_XML_CONTENT_TYPE;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.StringWriter;
import java.util.HashMap;
import java.util.Map;

import jakarta.faces.component.UIViewRoot;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.context.ResponseWriter;
import jakarta.faces.render.RenderKit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * The partial response is encoded in the response encoding of the application, the same one as a full page response. A request character encoding which the JVM
 * does not support never becomes the encoding of the partial response.
 */
class PartialResponseEncodingTest {

    private final Map<Object, Object> attributes = new HashMap<>();
    private ExternalContext externalContext;
    private FacesContext facesContext;
    private RenderKit renderKit;

    @BeforeEach
    void setUp() throws Exception {
        externalContext = mock(ExternalContext.class);
        when(externalContext.getResponseOutputWriter()).thenReturn(new StringWriter());
        renderKit = mock(RenderKit.class);
        when(renderKit.createResponseWriter(any(), anyString(), anyString())).thenReturn(mock(ResponseWriter.class));
        facesContext = mock(FacesContext.class);
        when(facesContext.getExternalContext()).thenReturn(externalContext);
        when(facesContext.getAttributes()).thenReturn(attributes);
        when(facesContext.getViewRoot()).thenReturn(mock(UIViewRoot.class, RETURNS_DEEP_STUBS));
        when(facesContext.getRenderKit()).thenReturn(renderKit);
    }

    @ParameterizedTest
    @ValueSource(strings = { "bogus", "UTF-7", "not a charset" })
    void unsupportedRequestEncodingFallsBackToUtf8(String requestEncoding) throws Exception {
        when(externalContext.getRequestCharacterEncoding()).thenReturn(requestEncoding);

        writePartialResponse();

        verify(externalContext, times(2)).setResponseCharacterEncoding(CHAR_ENCODING);
        verify(renderKit).createResponseWriter(any(), eq(TEXT_XML_CONTENT_TYPE), eq(CHAR_ENCODING));
    }

    @Test
    void encodingOfTheFaceletWinsOverTheRequestEncoding() throws Exception {
        when(externalContext.getRequestCharacterEncoding()).thenReturn("UTF-16LE");
        attributes.put(FACELETS_ENCODING_KEY, "ISO-8859-1");

        writePartialResponse();

        verify(externalContext, times(2)).setResponseCharacterEncoding("ISO-8859-1");
        verify(renderKit).createResponseWriter(any(), eq(TEXT_XML_CONTENT_TYPE), eq("ISO-8859-1"));
    }

    private void writePartialResponse() throws Exception {
        new PartialViewContextImpl(facesContext).getPartialResponseWriter().write("x");
    }

}

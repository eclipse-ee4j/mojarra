/*
 * Copyright (c) Contributors to Eclipse Foundation.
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.io.Writer;
import java.lang.reflect.Method;
import java.util.stream.Stream;

import javax.xml.parsers.DocumentBuilderFactory;

import jakarta.faces.FactoryFinder;
import jakarta.faces.application.ProjectStage;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.context.FacesContext;
import jakarta.faces.context.Flash;
import jakarta.faces.context.FlashFactory;
import jakarta.faces.context.ResponseWriter;
import jakarta.faces.event.ExceptionQueuedEvent;
import jakarta.faces.event.ExceptionQueuedEventContext;
import jakarta.faces.event.PhaseId;
import jakarta.faces.render.RenderKitFactory;

import org.glassfish.mojarra.lifecycle.LifecycleImpl;
import org.glassfish.mojarra.mock.MockHttpServletRequest;
import org.glassfish.mojarra.mock.MockHttpServletResponse;
import org.glassfish.mojarra.mock.MockRenderKit;
import org.glassfish.mojarra.mock.MockServletContext;
import org.glassfish.mojarra.mock.MockStateManager;
import org.glassfish.mojarra.renderkit.html_basic.HtmlResponseWriter;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.w3c.dom.Document;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

/**
 * Text written into a CDATA section of the partial response, such as an eval script or an ajax error message, has each CDATA end sequence split over two CDATA
 * sections, also one that only forms once characters not allowed in XML are removed. The text can neither break the partial response nor add an element, and
 * the text content of its element equals the allowed XML characters of the text.
 */
class PartialResponseCDATAEndTest {

    private final StringWriter output = new StringWriter();
    private FacesContextImpl facesContext;

    @BeforeEach
    void setUp() {
        FactoryFinder.releaseFactories();
        FactoryFinder.setFactory(FactoryFinder.RENDER_KIT_FACTORY, "org.glassfish.mojarra.mock.MockRenderKitFactory");
        FactoryFinder.setFactory(FactoryFinder.APPLICATION_FACTORY, "org.glassfish.mojarra.mock.MockApplicationFactory");
        FactoryFinder.setFactory(FactoryFinder.PARTIAL_VIEW_CONTEXT_FACTORY, PartialViewContextFactoryImpl.class.getName());
        FactoryFinder.setFactory(FactoryFinder.FLASH_FACTORY, UnavailableFlashFactory.class.getName());
        facesContext = new FacesContextImpl(
            new ExternalContextImpl(new MockServletContext(), new MockHttpServletRequest(), new BufferedResponse(output)),
            new LifecycleImpl()
        ) {

            @Override
            public boolean isProjectStage(ProjectStage stage) {
                return stage == ProjectStage.Development;
            }

        };

        RenderKitFactory renderKitFactory = (RenderKitFactory) FactoryFinder.getFactory(FactoryFinder.RENDER_KIT_FACTORY);
        renderKitFactory.addRenderKit(RenderKitFactory.HTML_BASIC_RENDER_KIT, new MockRenderKit() {

            @Override
            public ResponseWriter createResponseWriter(Writer writer, String contentTypeList, String characterEncoding) {
                return new HtmlResponseWriter(writer, contentTypeList, characterEncoding, null, null, true);
            }

        });

        UIViewRoot viewRoot = new UIViewRoot();
        viewRoot.setRenderKitId(RenderKitFactory.HTML_BASIC_RENDER_KIT);
        facesContext.setViewRoot(viewRoot);
        facesContext.getApplication().setStateManager(new MockStateManager() {

            @Override
            public String getViewState(FacesContext context) {
                return "state";
            }

        });
    }

    @AfterEach
    void tearDown() throws Exception {
        Method setCurrentInstance = FacesContext.class.getDeclaredMethod("setCurrentInstance", FacesContext.class);
        setCurrentInstance.setAccessible(true);
        setCurrentInstance.invoke(null, new Object[] { null });
        FactoryFinder.releaseFactories();
    }

    static Stream<Arguments> evalScripts() {
        return Stream.of(
            arguments("show([\"]]></eval><eval><![CDATA[injected();//\"]);", "show([\"]]></eval><eval><![CDATA[injected();//\"]);"),
            arguments("show([\"]]]>\"]);", "show([\"]]]>\"]);"),
            arguments("show([\"]]>\", \"]]>\"]);", "show([\"]]>\", \"]]>\"]);"),
            arguments("show([[1]]", "show([[1]]"),
            arguments("show([\"]]\u0000></eval><eval><![CDATA[injected();//\"]);", "show([\"]]></eval><eval><![CDATA[injected();//\"]);"),
            arguments("show([\"]\u0001]\uD800>\"]);", "show([\"]]>\"]);")
        );
    }

    static Stream<Arguments> errorMessages() {
        return Stream.of(
            arguments(
                "]]></error-message></error><eval><![CDATA[injected();]]></eval><error><error-name>x</error-name><error-message><![CDATA[",
                "]]></error-message></error><eval><![CDATA[injected();]]></eval><error><error-name>x</error-name><error-message><![CDATA["
            ),
            arguments("a]]]>b", "a]]]>b"),
            arguments("]]>]]>", "]]>]]>"),
            arguments("[[1]]", "[[1]]"),
            arguments(
                "]]\u0000></error-message></error><eval><![CDATA[injected();]]></eval><error><error-name>x</error-name><error-message><![CDATA[",
                "]]></error-message></error><eval><![CDATA[injected();]]></eval><error><error-name>x</error-name><error-message><![CDATA["
            ),
            arguments("a]]\uFFFE>b", "a]]>b")
        );
    }

    @ParameterizedTest
    @MethodSource("evalScripts")
    void evalScriptIsRenderedAsOneEvalElementWithAllowedXmlCharactersOfScript(String script, String expectedText) throws Exception {
        PartialViewContextImpl partialViewContext = (PartialViewContextImpl) facesContext.getPartialViewContext();
        partialViewContext.getEvalScripts().add(script);

        partialViewContext.processPartial(PhaseId.RENDER_RESPONSE);

        assertSingleElementWithText("eval", expectedText);
    }

    @ParameterizedTest
    @MethodSource("errorMessages")
    void ajaxErrorMessageIsRenderedAsOneErrorMessageElementWithAllowedXmlCharactersOfMessage(String message, String expectedText) throws Exception {
        AjaxExceptionHandlerImpl exceptionHandler = new AjaxExceptionHandlerImpl(new ExceptionHandlerImpl());
        exceptionHandler.processEvent(
            new ExceptionQueuedEvent(
                facesContext,
                new ExceptionQueuedEventContext(facesContext, new IllegalArgumentException(message))
            )
        );

        exceptionHandler.handle();

        Document response = assertSingleElementWithText("error-message", expectedText);
        assertEquals(0, response.getElementsByTagName("eval").getLength(), output.toString());
    }

    private Document assertSingleElementWithText(String elementName, String text) throws Exception {
        Document response = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new InputSource(new StringReader(output.toString())));
        NodeList elements = response.getElementsByTagName(elementName);
        assertEquals(1, elements.getLength(), output.toString());
        assertEquals(text, elements.item(0).getTextContent());
        return response;
    }

    private static class BufferedResponse extends MockHttpServletResponse {

        private final PrintWriter writer;

        BufferedResponse(StringWriter output) {
            writer = new PrintWriter(output);
        }

        @Override
        public PrintWriter getWriter() {
            return writer;
        }

        @Override
        public boolean isCommitted() {
            return false;
        }

        @Override
        public int getBufferSize() {
            return 0;
        }

        @Override
        public void setBufferSize(int size) {
            // NOOP.
        }

        @Override
        public void addHeader(String name, String value) {
            // NOOP.
        }

        @Override
        public void reset() {
            // NOOP.
        }

    }

    /**
     * Makes the flash unavailable, which processPartial tolerates; the test needs no flash.
     */
    public static class UnavailableFlashFactory extends FlashFactory {

        public UnavailableFlashFactory() {
            super(null);
        }

        @Override
        public Flash getFlash(boolean create) {
            throw new UnsupportedOperationException();
        }

    }

}

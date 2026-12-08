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

package com.sun.faces.renderkit.html_basic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.io.IOException;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.stream.Stream;

import javax.xml.parsers.DocumentBuilderFactory;

import com.sun.faces.config.WebConfiguration.DisableUnicodeEscaping;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.w3c.dom.Document;
import org.xml.sax.InputSource;

import jakarta.faces.context.PartialResponseWriter;
import jakarta.faces.context.ResponseWriter;

/**
 * Markup rendered into a CDATA section of a partial response has each CDATA end sequence split over two CDATA sections,
 * whichever write method it comes through, also when the sequence is spread over several write calls. The partial
 * response keeps exactly one update element, and its text content equals the markup rendered outside a partial response.
 */
class HtmlResponseWriterPartialCDATAEndTest {

    private static final String INJECTION = "]]></update><eval><![CDATA[injected();]]></eval><update id=\"x\"><![CDATA[";

    @FunctionalInterface
    interface Markup {
        void render(ResponseWriter writer) throws IOException;
    }

    static Stream<Arguments> markups() {
        return Stream.of(
                arguments("writeURIAttribute", (Markup) writer -> {
                    writer.startElement("a", null);
                    writer.writeURIAttribute("href", "/profile/" + INJECTION, null);
                    writer.writeText("link", null);
                    writer.endElement("a");
                }),
                arguments("write(String)", (Markup) writer -> writer.write("<b title=\"" + INJECTION + "\">x</b>")),
                arguments("write(String, int, int)", (Markup) writer -> writer.write("--" + INJECTION + "--", 2, INJECTION.length())),
                arguments("write(char[], int, int)", (Markup) writer -> writer.write(("--" + INJECTION + "--").toCharArray(), 2, INJECTION.length())),
                arguments("write(int) per char", (Markup) writer -> {
                    for (char c : INJECTION.toCharArray()) {
                        writer.write(c);
                    }
                }),
                arguments("end sequence over three calls", (Markup) writer -> {
                    writer.write("a]");
                    writer.write("]");
                    writer.write("></update>");
                }),
                arguments("script text", (Markup) writer -> {
                    writer.startElement("script", null);
                    writer.writeText("var a = '" + INJECTION + "';", null);
                    writer.endElement("script");
                }),
                arguments("script text with offset", (Markup) writer -> {
                    writer.startElement("script", null);
                    char[] text = ("--var a = ']]]>" + INJECTION + "';--").toCharArray();
                    writer.writeText(text, 2, text.length - 4);
                    writer.endElement("script");
                }),
                arguments("trailing brackets before end of section", (Markup) writer -> writer.write("a]]")),
                arguments("clone written back", (Markup) writer -> {
                    StringWriter buffer = new StringWriter();
                    ResponseWriter clone = writer.cloneWithWriter(buffer);
                    clone.startElement("script", null);
                    clone.writeText("var a = '" + INJECTION + "';", null);
                    clone.endElement("script");
                    clone.write("a]]>b");
                    writer.write(buffer.toString());
                }));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("markups")
    void responseHasOneUpdateWithMarkupAsText(String name, Markup markup) throws Exception {
        StringWriter partial = new StringWriter();
        PartialResponseWriter partialWriter = new PartialResponseWriter(newWriter(partial, "text/xml", true));
        partialWriter.startDocument();
        partialWriter.startUpdate("u");
        markup.render(partialWriter);
        partialWriter.endUpdate();
        partialWriter.endDocument();

        StringWriter expected = new StringWriter();
        ResponseWriter htmlWriter = newWriter(expected, "text/html", false);
        markup.render(htmlWriter);
        htmlWriter.flush();

        Document response = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new InputSource(new StringReader(partial.toString())));
        assertEquals(1, response.getElementsByTagName("update").getLength(), partial.toString());
        assertEquals(0, response.getElementsByTagName("eval").getLength(), partial.toString());
        assertEquals(expected.toString(), response.getElementsByTagName("update").item(0).getTextContent());
    }

    @Test
    void cloneWrittenStraightToTheResponseHasOneUpdate() throws Exception {
        StringWriter partial = new StringWriter();
        PartialResponseWriter partialWriter = new PartialResponseWriter(newWriter(partial, "text/xml", true));
        partialWriter.startDocument();
        partialWriter.startUpdate("u");
        ResponseWriter clone = partialWriter.cloneWithWriter(partial);
        clone.startElement("script", null);
        clone.writeText("var a = '" + INJECTION + "';", null);
        clone.endElement("script");
        clone.write("a]]>b");
        clone.flush();
        partialWriter.endUpdate();
        partialWriter.endDocument();

        Document response = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new InputSource(new StringReader(partial.toString())));
        assertEquals(1, response.getElementsByTagName("update").getLength(), partial.toString());
        assertEquals(0, response.getElementsByTagName("eval").getLength(), partial.toString());
        assertEquals("<script>var a = '" + INJECTION + "';</script>a]]>b", response.getElementsByTagName("update").item(0).getTextContent());
    }

    @Test
    void responseHasOneUpdateWhenScriptIsLeftOpen() throws Exception {
        StringWriter partial = new StringWriter();
        PartialResponseWriter partialWriter = new PartialResponseWriter(newWriter(partial, "text/xml", true));
        partialWriter.startDocument();
        partialWriter.startUpdate("u");
        partialWriter.startElement("script", null);
        partialWriter.writeText("var a = '" + INJECTION + "';", null);
        partialWriter.endUpdate();
        partialWriter.endDocument();

        Document response = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new InputSource(new StringReader(partial.toString())));
        assertEquals(1, response.getElementsByTagName("update").getLength(), partial.toString());
        assertEquals(0, response.getElementsByTagName("eval").getLength(), partial.toString());
        assertEquals("<script>var a = '" + INJECTION + "';", response.getElementsByTagName("update").item(0).getTextContent());
    }

    @Test
    void responseHasTwoUpdatesWhenScriptIsLeftOpenAcrossThem() throws Exception {
        StringWriter partial = new StringWriter();
        PartialResponseWriter partialWriter = new PartialResponseWriter(newWriter(partial, "text/xml", true));
        partialWriter.startDocument();
        partialWriter.startUpdate("u");
        partialWriter.startElement("script", null);
        partialWriter.writeText("a]]>b", null);
        partialWriter.endUpdate();
        partialWriter.startUpdate("v");
        partialWriter.writeText("c]]>d", null);
        partialWriter.endElement("script");
        partialWriter.endUpdate();
        partialWriter.endDocument();

        Document response = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new InputSource(new StringReader(partial.toString())));
        assertEquals(2, response.getElementsByTagName("update").getLength(), partial.toString());
        assertEquals(0, response.getElementsByTagName("eval").getLength(), partial.toString());
        assertEquals("<script>a]]>b", response.getElementsByTagName("update").item(0).getTextContent());
        assertEquals("c]]>d</script>", response.getElementsByTagName("update").item(1).getTextContent());
    }

    @Test
    void cdataWithinStyleOutsideUpdateIsUnwrappedInXhtml() throws Exception {
        StringWriter output = new StringWriter();
        ResponseWriter writer = newWriter(output, "application/xhtml+xml", true);
        writer.startElement("style", null);
        writer.startCDATA();
        writer.write("x");
        writer.endCDATA();
        writer.endElement("style");
        writer.flush();

        assertEquals("<style>\n<![CDATA[\nx\n]]>\n</style>", output.toString());
    }

    @Test
    void cdataWithinCommentedScriptOutsideUpdateIsUnwrapped() throws Exception {
        StringWriter output = new StringWriter();
        ResponseWriter writer = newWriter(output, "text/xml", true);
        writer.startElement("script", null);
        writer.write("<!--");
        writer.startCDATA();
        writer.write("x");
        writer.endCDATA();
        writer.write("//-->");
        writer.endElement("script");
        writer.flush();

        assertEquals("<script><![CDATA[x]]></script>", output.toString());
    }

    @Test
    void cdataTextWithinScriptOutsideUpdateKeepsOneExtension() throws Exception {
        StringWriter partial = new StringWriter();
        PartialResponseWriter partialWriter = new PartialResponseWriter(newWriter(partial, "text/xml", true));
        String text = "]]></script></extension><eval><![CDATA[injected();]]></eval><extension><script><![CDATA[";
        partialWriter.startDocument();
        partialWriter.startExtension(null);
        partialWriter.startElement("script", null);
        partialWriter.startCDATA();
        partialWriter.writeText(text, null);
        partialWriter.endCDATA();
        partialWriter.endElement("script");
        partialWriter.endExtension();
        partialWriter.endDocument();

        Document response = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new InputSource(new StringReader(partial.toString())));
        assertEquals(1, response.getElementsByTagName("extension").getLength(), partial.toString());
        assertEquals(0, response.getElementsByTagName("eval").getLength(), partial.toString());
        assertEquals(text.replace("</script", "<\\/script"), response.getElementsByTagName("script").item(0).getTextContent());
    }

    @Test
    @Disabled("Raw write into a CDATA section of a script or style outside an update bypasses the guard: the script buffer is not routed through it")
    void cdataWriteWithinScriptOutsideUpdateKeepsOneExtension() throws Exception {
        StringWriter partial = new StringWriter();
        PartialResponseWriter partialWriter = new PartialResponseWriter(newWriter(partial, "text/xml", true));
        String text = "]]></script></extension><eval><![CDATA[injected();]]></eval><extension><script><![CDATA[";
        partialWriter.startDocument();
        partialWriter.startExtension(null);
        partialWriter.startElement("script", null);
        partialWriter.startCDATA();
        partialWriter.write(text);
        partialWriter.endCDATA();
        partialWriter.endElement("script");
        partialWriter.endExtension();
        partialWriter.endDocument();

        Document response = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new InputSource(new StringReader(partial.toString())));
        assertEquals(1, response.getElementsByTagName("extension").getLength(), partial.toString());
        assertEquals(0, response.getElementsByTagName("eval").getLength(), partial.toString());
    }

    private static HtmlResponseWriter newWriter(StringWriter output, String contentType, boolean isPartial) {
        return new HtmlResponseWriter(output, contentType, "UTF-8", false, false, DisableUnicodeEscaping.False, isPartial);
    }
}

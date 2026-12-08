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
package org.glassfish.mojarra.renderkit.html_basic;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.StringReader;
import java.io.StringWriter;

import javax.xml.parsers.DocumentBuilderFactory;

import jakarta.faces.context.ResponseWriter;

import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.xml.sax.InputSource;

/**
 * On an XHTML page, the content of a script or style element is written within a CDATA section of the writer. No content can end that section: the XML parser
 * yields the content as it was, and no element from it.
 */
class HtmlResponseWriterXhtmlCdataEndTest {

    private static final String INJECTION = "]]><b>x</b><![CDATA[";

    @Test
    void cdataEndInScriptTextStaysText() throws Exception {
        Document document = parse(writeWithin("script", "var a = \"" + INJECTION + "\";"));

        assertEquals(0, document.getElementsByTagName("b").getLength());
        assertEquals("\n//\nvar a = \"" + INJECTION + "\";\n//\n", document.getDocumentElement().getTextContent());
    }

    @Test
    void cdataEndInStyleTextStaysText() throws Exception {
        Document document = parse(writeWithin("style", ".a{content:\"" + INJECTION + "\"}"));

        assertEquals(0, document.getElementsByTagName("b").getLength());
        assertEquals("\n\n.a{content:\"" + INJECTION + "\"}\n\n", document.getDocumentElement().getTextContent());
    }

    @Test
    void cdataEndInScriptTextWithinOwnCdataWrapperStaysText() throws Exception {
        StringWriter output = new StringWriter();
        HtmlResponseWriter writer = new HtmlResponseWriter(output, "application/xhtml+xml", "UTF-8");
        writer.startElement("script", null);
        writer.write("//<![CDATA[\nvar a = \"");
        writer.writeText(INJECTION, null);
        writer.write("\";\n//]]>");
        writer.endElement("script");
        writer.close();
        Document document = parse(output.toString());

        assertEquals(0, document.getElementsByTagName("b").getLength());
        assertEquals("\n//\n\nvar a = \"" + INJECTION + "\";\n\n//\n", document.getDocumentElement().getTextContent());
    }

    @Test
    void cdataEndSplitOverTwoTextsStaysText() throws Exception {
        StringWriter output = new StringWriter();
        HtmlResponseWriter writer = new HtmlResponseWriter(output, "application/xhtml+xml", "UTF-8");
        writer.startElement("script", null);
        writer.writeText("var a = \"]]", null);
        writer.writeText("><b>x</b>\";", null);
        writer.endElement("script");
        writer.close();
        Document document = parse(output.toString());

        assertEquals(0, document.getElementsByTagName("b").getLength());
        assertEquals("\n//\nvar a = \"]]><b>x</b>\";\n//\n", document.getDocumentElement().getTextContent());
    }

    @Test
    void scriptComparingNestedIndexKeepsWellFormed() throws Exception {
        Document document = parse(writeWithin("script", "if (a[b[0]]>1) {}"));

        assertEquals("\n//\nif (a[b[0]]>1) {}\n//\n", document.getDocumentElement().getTextContent());
    }

    @Test
    void cdataEndAfterRawWrittenBracketsStaysText() throws Exception {
        StringWriter output = new StringWriter();
        HtmlResponseWriter writer = newXhtmlWriter(output);
        writer.startElement("script", null);
        writer.write("var a = \"]]");
        writer.writeText("><b>x</b>\";", null);
        writer.endElement("script");
        writer.close();
        Document document = parse(output.toString());

        assertEquals(0, document.getElementsByTagName("b").getLength());
        assertEquals("\n//\nvar a = \"]]><b>x</b>\";\n//\n", document.getDocumentElement().getTextContent());
    }

    @Test
    void cdataEndWrittenPerCharStaysText() throws Exception {
        StringWriter output = new StringWriter();
        HtmlResponseWriter writer = newXhtmlWriter(output);
        writer.startElement("script", null);
        writer.writeText(']');
        writer.writeText(']');
        writer.writeText('>');
        writer.writeText("<b>x</b>", null);
        writer.endElement("script");
        writer.close();
        Document document = parse(output.toString());

        assertEquals(0, document.getElementsByTagName("b").getLength());
        assertEquals("\n//\n]]><b>x</b>\n//\n", document.getDocumentElement().getTextContent());
    }

    @Test
    void cdataEndFromCharArrayRangeStaysText() throws Exception {
        StringWriter output = new StringWriter();
        HtmlResponseWriter writer = newXhtmlWriter(output);
        char[] text = ("x" + INJECTION + "x").toCharArray();
        writer.startElement("script", null);
        writer.writeText(text, 1, text.length - 2);
        writer.endElement("script");
        writer.close();
        Document document = parse(output.toString());

        assertEquals(0, document.getElementsByTagName("b").getLength());
        assertEquals("\n//\n" + INJECTION + "\n//\n", document.getDocumentElement().getTextContent());
    }

    @Test
    void cdataEndWrittenByCloneWithinScriptStaysText() throws Exception {
        StringWriter output = new StringWriter();
        HtmlResponseWriter writer = newXhtmlWriter(output);
        writer.startElement("script", null);
        writer.writeText("var a = \"", null);
        StringWriter captured = new StringWriter();
        ResponseWriter clone = writer.cloneWithWriter(captured);
        clone.writeText(INJECTION, null);
        clone.flush();
        writer.write(captured.toString());
        writer.writeText("\";", null);
        writer.endElement("script");
        writer.close();
        Document document = parse(output.toString());

        assertEquals(0, document.getElementsByTagName("b").getLength());
        assertEquals("\n//\nvar a = \"" + INJECTION + "\";\n//\n", document.getDocumentElement().getTextContent());
    }

    @Test
    void cdataEndWrittenByCloneBeforeScriptStartTagIsClosedStaysText() throws Exception {
        StringWriter output = new StringWriter();
        HtmlResponseWriter writer = newXhtmlWriter(output);
        writer.startElement("script", null);
        StringWriter captured = new StringWriter();
        ResponseWriter clone = writer.cloneWithWriter(captured);
        clone.writeText(INJECTION, null);
        clone.flush();
        writer.write(captured.toString());
        writer.endElement("script");
        writer.close();
        Document document = parse(output.toString());

        assertEquals(0, document.getElementsByTagName("b").getLength());
        assertEquals("\n//\n" + INJECTION + "\n//\n", document.getDocumentElement().getTextContent());
    }

    @Test
    void scriptWithSourceHasNoCdataSectionToSplit() throws Exception {
        StringWriter output = new StringWriter();
        HtmlResponseWriter writer = newXhtmlWriter(output);
        writer.startElement("div", null);
        writer.startElement("span", null);
        writer.endElement("span");
        writer.startElement("script", null);
        writer.writeAttribute("src", "a.js", null);
        writer.writeText("a[0]>1", null);
        writer.endElement("script");
        writer.endElement("div");
        writer.close();

        assertEquals("a[0]>1", parse(output.toString()).getElementsByTagName("script").item(0).getTextContent());
    }

    @Test
    void scriptOnHtmlPageHasNoCdataSectionToSplit() throws Exception {
        StringWriter output = new StringWriter();
        HtmlResponseWriter writer = new HtmlResponseWriter(output, "text/html", "UTF-8");
        writer.startElement("script", null);
        writer.writeText("a[b[0]]>1", null);
        writer.endElement("script");
        writer.close();

        assertEquals("<script>a[b[0]]>1</script>", output.toString());
    }

    private static HtmlResponseWriter newXhtmlWriter(StringWriter output) {
        return new HtmlResponseWriter(output, "application/xhtml+xml", "UTF-8");
    }

    private static String writeWithin(String element, String text) throws Exception {
        StringWriter output = new StringWriter();
        HtmlResponseWriter writer = new HtmlResponseWriter(output, "application/xhtml+xml", "UTF-8");
        writer.startElement(element, null);
        writer.writeText(text, null);
        writer.endElement(element);
        writer.close();
        return output.toString();
    }

    private static Document parse(String xml) throws Exception {
        return DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
    }

}

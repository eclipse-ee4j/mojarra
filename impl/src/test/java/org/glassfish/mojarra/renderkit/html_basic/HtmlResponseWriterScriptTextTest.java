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

import java.io.IOException;
import java.io.StringWriter;

import jakarta.faces.context.ResponseWriter;

import org.junit.jupiter.api.Test;

/**
 * Text within a script or style element is not escaped as HTML, but no text can end the element: the end tag of the element itself is written as
 * <code>&lt;\/script</code> or <code>&lt;\/style</code>, in any case and also when it is split over several texts. Other end tags, such as those of a client
 * side template, stay as they are.
 */
class HtmlResponseWriterScriptTextTest {

    @Test
    void endTagOpeningInScriptTextIsEscaped() throws IOException {
        assertEquals("<script>var a = \"<\\/script><b>\";</script>", writeWithin("script", "var a = \"</script><b>\";"));
    }

    @Test
    void endTagOpeningInStyleTextIsEscaped() throws IOException {
        assertEquals("<style>.a{content:\"<\\/style>\"}</style>", writeWithin("style", ".a{content:\"</style>\"}"));
    }

    @Test
    void endTagOpeningSplitOverSeveralTextsIsEscaped() throws IOException {
        StringWriter output = new StringWriter();
        HtmlResponseWriter writer = new HtmlResponseWriter(output, "text/html", "UTF-8");
        writer.startElement("script", null);
        writer.writeText("a<", null);
        writer.writeText('/');
        writer.writeText(new char[] { 's', 'c', 'r' }, 0, 3);
        writer.writeText("ipt>", null);
        writer.endElement("script");
        writer.close();

        assertEquals("<script>a<\\/script></script>", output.toString());
    }

    @Test
    void endTagInScriptTextIsEscapedInAnyCase() throws IOException {
        assertEquals("<script>\"<\\/ScRiPt >\"</script>", writeWithin("script", "\"</ScRiPt >\""));
    }

    @Test
    void otherEndTagsInScriptTextStayAsTheyAre() throws IOException {
        assertEquals("<script><div>x</div></style></script>", writeWithin("script", "<div>x</div></style>"));
    }

    @Test
    void endTagOpeningCompletedByTextAfterRawWriteIsEscaped() throws IOException {
        StringWriter output = new StringWriter();
        HtmlResponseWriter writer = new HtmlResponseWriter(output, "text/html", "UTF-8");
        writer.startElement("script", null);
        writer.writeText("x", null);
        writer.write("<");
        writer.writeText("/script>", null);
        writer.endElement("script");
        writer.close();

        assertEquals("<script>x<\\/script></script>", output.toString());
    }

    @Test
    void lessThanFollowedByRawWriteIsNoEndTagOpening() throws IOException {
        StringWriter output = new StringWriter();
        HtmlResponseWriter writer = new HtmlResponseWriter(output, "text/html", "UTF-8");
        writer.startElement("script", null);
        writer.writeText("a<", null);
        writer.write("b");
        writer.writeText("/script", null);
        writer.endElement("script");
        writer.close();

        assertEquals("<script>a<b/script</script>", output.toString());
    }

    @Test
    void endTagOpeningInScriptTextIsEscapedWithinCdata() throws IOException {
        StringWriter output = new StringWriter();
        HtmlResponseWriter writer = new HtmlResponseWriter(output, "application/xhtml+xml", "UTF-8");
        writer.startElement("script", null);
        writer.writeText("var a = \"</script>\";", null);
        writer.endElement("script");
        writer.close();

        assertEquals("<script>\n//<![CDATA[\nvar a = \"<\\/script>\";\n//]]>\n</script>", output.toString());
    }

    @Test
    void endTagOpeningWrittenByCloneWithinScriptIsEscaped() throws IOException {
        StringWriter output = new StringWriter();
        HtmlResponseWriter writer = new HtmlResponseWriter(output, "text/html", "UTF-8");
        writer.startElement("script", null);
        writer.writeText("", null);
        ResponseWriter clone = writer.cloneWithWriter(output);
        clone.writeText("x=\"</script><b>\"", null);
        clone.flush();
        writer.endElement("script");
        writer.close();

        assertEquals("<script>x=\"<\\/script><b>\"</script>", output.toString());
    }

    @Test
    void textOutsideScriptAndStyleIsEscapedAsHtml() throws IOException {
        assertEquals("<p>&lt;/p&gt;</p>", writeWithin("p", "</p>"));
    }

    private static String writeWithin(String element, String text) throws IOException {
        StringWriter output = new StringWriter();
        HtmlResponseWriter writer = new HtmlResponseWriter(output, "text/html", "UTF-8");
        writer.startElement(element, null);
        writer.writeText(text, null);
        writer.endElement(element);
        writer.close();
        return output.toString();
    }

}

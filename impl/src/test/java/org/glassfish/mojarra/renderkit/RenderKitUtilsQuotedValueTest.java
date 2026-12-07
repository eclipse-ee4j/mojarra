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

package org.glassfish.mojarra.renderkit;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * {@link RenderKitUtils#appendQuotedValue(StringBuilder, String)} produces a single quoted JavaScript string literal. It must stay a valid literal for every
 * value, and it must evaluate back to the original value. The literal also ends up in the unescaped text of a script element, where a raw <code>&lt;</code> can
 * end the element or change how the HTML parser finds its end.
 */
class RenderKitUtilsQuotedValueTest {

    private static String quote(String value) {
        StringBuilder builder = new StringBuilder();
        RenderKitUtils.appendQuotedValue(builder, value);
        return builder.toString();
    }

    @Test
    void plainValueIsOnlyWrappedInSingleQuotes() {
        assertEquals("'foo bar:baz/1.2'", quote("foo bar:baz/1.2"));
        assertEquals("''", quote(""));
    }

    @Test
    void nonAsciiCharactersAndSurrogatePairsAreKeptAsIs() {
        assertEquals("'\u20ac\ud83d\ude00'", quote("\u20ac\ud83d\ude00"));
    }

    @Test
    void singleQuoteAndBackslashAreEscaped() {
        assertEquals("'it\\'s a \\\\'", quote("it's a \\"));
    }

    @Test
    void lineTerminatorsAreUnicodeEscaped() {
        assertEquals("'a\\u000ab\\u000dc\\u2028d\\u2029e'", quote("a\nb\rc\u2028d\u2029e"));
    }

    @Test
    void controlCharactersAreUnicodeEscaped() {
        assertEquals("'\\u0000\\u0009\\u001f'", quote("\u0000\t\u001f"));
    }

    @Test
    void htmlSignificantCharactersAreUnicodeEscaped() {
        assertEquals("'a \\u003c b \\u0026\\u0026 c \\u003e d'", quote("a < b && c > d"));
    }

    @Test
    void scriptEndTagCannotEndScriptElement() {
        assertEquals("'\\u003c/script\\u003e\\u003cimg src=x\\u003e'", quote("</script><img src=x>"));
    }

    @Test
    void commentOpenerCannotChangeScriptElementParsing() {
        assertEquals("'\\u003c!--\\u003cscript\\u003e'", quote("<!--<script>"));
    }

}

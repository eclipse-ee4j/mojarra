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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.faces.component.Doctype;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * A doctype declaration cannot escape its content, so a root element, public or system identifier which would end the declaration or its quoted identifier is
 * refused.
 */
class DoctypeRendererTest {

    @Test
    void doctypeWithIdentifiersIsDeclared() {
        assertEquals(
            "<!DOCTYPE html PUBLIC \"-//W3C//DTD XHTML 1.0 Transitional//EN\" \"http://www.w3.org/TR/xhtml1/DTD/xhtml1-transitional.dtd\">",
            DoctypeRenderer.toString(doctype("html", "-//W3C//DTD XHTML 1.0 Transitional//EN", "http://www.w3.org/TR/xhtml1/DTD/xhtml1-transitional.dtd"))
        );
    }

    @Test
    void systemIdentifierWithLineBreakIsDeclared() {
        assertEquals("<!DOCTYPE html SYSTEM \"a\nb.dtd\">", DoctypeRenderer.toString(doctype("html", null, "a\nb.dtd")));
    }

    @ParameterizedTest
    @ValueSource(strings = { "<", ">", "\"" })
    void identifierWhichWouldEndTheDeclarationIsRefused(String character) {
        assertThrows(IllegalArgumentException.class, () -> DoctypeRenderer.toString(doctype("html" + character, null, null)));
        assertThrows(IllegalArgumentException.class, () -> DoctypeRenderer.toString(doctype("html", "-//X" + character, null)));
        assertThrows(IllegalArgumentException.class, () -> DoctypeRenderer.toString(doctype("html", null, "x.dtd" + character)));
    }

    private static Doctype doctype(String rootElement, String publicId, String systemId) {
        Doctype doctype = mock(Doctype.class);
        when(doctype.getRootElement()).thenReturn(rootElement);
        when(doctype.getPublic()).thenReturn(publicId);
        when(doctype.getSystem()).thenReturn(systemId);
        return doctype;
    }

}

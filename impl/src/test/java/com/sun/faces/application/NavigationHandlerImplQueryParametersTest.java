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

package com.sun.faces.application;

import static com.sun.faces.application.NavigationHandlerImpl.getQueryParameters;
import static java.nio.charset.StandardCharsets.ISO_8859_1;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * The query string of an outcome is URL-encoded, and must be preserved in the target URL. So its names and values are
 * URL-decoded into the parameters of the navigation case, which hold plain values, like the redirect parameters of a
 * navigation rule. The view handler and the external context encode them once into the target URL.
 */
class NavigationHandlerImplQueryParametersTest {

    @Test
    void namesAndValuesAreDecoded() {
        assertEquals(Map.of("a[0]", List.of("Laurel & Hardy", "café")), getQueryParameters("a%5B0%5D=Laurel+%26+Hardy&a%5B0%5D=caf%C3%A9", UTF_8.name()));
    }

    @Test
    void valuesAreDecodedWithGivenEncoding() {
        assertEquals(Map.of("q", List.of("café")), getQueryParameters("q=caf%E9", ISO_8859_1.name()));
    }

    @Test
    void orderOfParametersIsKept() {
        assertEquals(List.of("z", "a"), new ArrayList<>(getQueryParameters("z=1&a=2", UTF_8.name()).keySet()));
    }

    /**
     * A value is never evaluated as an expression, also not when it holds one after decoding.
     */
    @Test
    void valueWhichHoldsExpressionAfterDecodingIsEmptied() {
        assertEquals(Map.of("q", List.of("")), getQueryParameters("q=%23%7Bbean.q%7D", UTF_8.name()));
    }

    @Test
    void valueWhichHoldsDollarExpressionAfterDecodingIsEmptied() {
        assertEquals(Map.of("q", List.of("")), getQueryParameters("q=%24%7Bbean.q%7D", UTF_8.name()));
    }

    /**
     * Names are never evaluated, so a name which holds an expression after decoding is kept as text.
     */
    @Test
    void nameWhichHoldsExpressionAfterDecodingIsKept() {
        assertEquals(Map.of("#{n}", List.of("1")), getQueryParameters("%23%7Bn%7D=1", UTF_8.name()));
    }

    @Test
    void valueIsEverythingAfterFirstEqualsSign() {
        assertEquals(Map.of("a", List.of("="), "", List.of("v")), getQueryParameters("a==&=v", UTF_8.name()));
    }

    @Test
    void surroundingWhitespaceOfValueIsKept() {
        assertEquals(Map.of("q", List.of(" x ")), getQueryParameters("q=+x+", UTF_8.name()));
    }

    @Test
    void elementWithoutValueIsIgnored() {
        assertNull(getQueryParameters("q", UTF_8.name()));
    }

    @Test
    void valueWhichIsNotUrlEncodedIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> getQueryParameters("q=50%", UTF_8.name()));
    }

}

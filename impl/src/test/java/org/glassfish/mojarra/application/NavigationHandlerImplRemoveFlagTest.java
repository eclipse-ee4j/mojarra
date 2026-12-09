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
package org.glassfish.mojarra.application;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.glassfish.mojarra.application.NavigationHandlerImpl.getQueryParameters;
import static org.glassfish.mojarra.application.NavigationHandlerImpl.removeFlag;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/**
 * A flag such as faces-redirect=true in the query string of an outcome is a whole parameter of that query string, and is set only by the value true. It is
 * taken out of the parameters of the navigation case whatever its value, so it never ends up in the target URL.
 */
class NavigationHandlerImplRemoveFlagTest {

    @Test
    void flagWithValueTrueIsRemoved() {
        Map<String, List<String>> parameters = getQueryParameters("a=1&faces-redirect=true", UTF_8.name());
        assertTrue(removeFlag(parameters, "faces-redirect"));
        assertEquals(Map.of("a", List.of("1")), parameters);
    }

    @Test
    void flagAfterHtmlEscapedSeparatorIsRemoved() {
        Map<String, List<String>> parameters = getQueryParameters("a=1&amp;faces-redirect=true", UTF_8.name());
        assertTrue(removeFlag(parameters, "faces-redirect"));
        assertEquals(Map.of("a", List.of("1")), parameters);
    }

    @Test
    void repeatedFlagIsRemoved() {
        Map<String, List<String>> parameters = getQueryParameters("faces-redirect=true&faces-redirect=true", UTF_8.name());
        assertTrue(removeFlag(parameters, "faces-redirect"));
        assertEquals(Map.of(), parameters);
    }

    @Test
    void flagWithValueFalseIsRemovedAndNotSet() {
        Map<String, List<String>> parameters = getQueryParameters("faces-redirect=false", UTF_8.name());
        assertFalse(removeFlag(parameters, "faces-redirect"));
        assertEquals(Map.of(), parameters);
    }

    @Test
    void flagWithValueInUpperCaseIsRemovedAndNotSet() {
        Map<String, List<String>> parameters = getQueryParameters("faces-redirect=TRUE", UTF_8.name());
        assertFalse(removeFlag(parameters, "faces-redirect"));
        assertEquals(Map.of(), parameters);
    }

    @Test
    void flagWithLongerValueIsRemovedAndNotSet() {
        Map<String, List<String>> parameters = getQueryParameters("faces-redirect=truex", UTF_8.name());
        assertFalse(removeFlag(parameters, "faces-redirect"));
        assertEquals(Map.of(), parameters);
    }

    @Test
    void parameterWithLongerNameIsKept() {
        Map<String, List<String>> parameters = getQueryParameters("xfaces-redirect=true", UTF_8.name());
        assertFalse(removeFlag(parameters, "faces-redirect"));
        assertEquals(Map.of("xfaces-redirect", List.of("true")), parameters);
    }

    @Test
    void flagAsValueOfOtherParameterIsKept() {
        Map<String, List<String>> parameters = getQueryParameters("q=faces-redirect=true", UTF_8.name());
        assertFalse(removeFlag(parameters, "faces-redirect"));
        assertEquals(Map.of("q", List.of("faces-redirect=true")), parameters);
    }

    @Test
    void flagWithValueTrueAmongOtherValuesIsRemoved() {
        Map<String, List<String>> parameters = getQueryParameters("faces-redirect=false&faces-redirect=true", UTF_8.name());
        assertTrue(removeFlag(parameters, "faces-redirect"));
        assertEquals(Map.of(), parameters);
    }

    @Test
    void flagWithUrlEncodedNameIsRemoved() {
        Map<String, List<String>> parameters = getQueryParameters("faces%2Dredirect=true", UTF_8.name());
        assertTrue(removeFlag(parameters, "faces-redirect"));
        assertEquals(Map.of(), parameters);
    }

    /**
     * A value which holds an expression is never evaluated, so it is never the value true.
     */
    @Test
    void flagWithExpressionValueIsRemovedAndNotSet() {
        Map<String, List<String>> parameters = getQueryParameters("faces-redirect=%23%7Bbean.flag%7D", UTF_8.name());
        assertFalse(removeFlag(parameters, "faces-redirect"));
        assertEquals(Map.of(), parameters);
    }

}

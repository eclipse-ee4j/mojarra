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
package com.sun.faces.cdi.clientwindow;

import static com.sun.faces.config.WebConfiguration.WebContextInitParameter.NumberOfClientWindows;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.sun.faces.config.WebConfiguration;

/**
 * {@code jakarta.faces.NUMBER_OF_CLIENT_WINDOWS} is a positive number; any other value gives its default.
 */
class NumberOfClientWindowsTest {

    private static final int DEFAULT = Integer.parseInt(NumberOfClientWindows.getDefaultValue());

    @ParameterizedTest
    @ValueSource(strings = { "1", "3", "250" })
    void positiveNumberIsTaken(String value) {
        assertEquals(Integer.parseInt(value), parse(value));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = { "", "0", "-1", "-2", "01", " 5", "abc", "99999999999" })
    void otherValueGivesDefault(String value) {
        assertEquals(DEFAULT, parse(value));
    }

    private static int parse(String value) {
        WebConfiguration webConfiguration = mock(WebConfiguration.class);
        when(webConfiguration.getOptionValue(NumberOfClientWindows)).thenReturn(value);
        return ClientWindowScopeContextManager.parseNumberOfClientWindows(webConfiguration);
    }
}

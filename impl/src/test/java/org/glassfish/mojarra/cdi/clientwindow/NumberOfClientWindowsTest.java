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
package org.glassfish.mojarra.cdi.clientwindow;

import static jakarta.faces.lifecycle.ClientWindow.NUMBER_OF_CLIENT_WINDOWS_DEFAULT_VALUE;
import static jakarta.faces.lifecycle.ClientWindow.NUMBER_OF_CLIENT_WINDOWS_PARAM_NAME;
import static java.util.Collections.emptyEnumeration;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.servlet.ServletContext;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * {@code jakarta.faces.NUMBER_OF_CLIENT_WINDOWS} is a positive number; a number below 1 gives its default.
 */
class NumberOfClientWindowsTest {

    @ParameterizedTest
    @ValueSource(strings = { "1", "3", "250" })
    void positiveNumberIsTaken(String value) {
        assertEquals(Integer.parseInt(value), getNumberOfClientWindows(value));
    }

    @ParameterizedTest
    @ValueSource(strings = { "0", "-1", "-2" })
    void numberBelowOneGivesDefault(String value) {
        assertEquals(NUMBER_OF_CLIENT_WINDOWS_DEFAULT_VALUE, getNumberOfClientWindows(value));
    }

    private static int getNumberOfClientWindows(String value) {
        ServletContext servletContext = mock(ServletContext.class);
        when(servletContext.getInitParameterNames()).thenReturn(emptyEnumeration());
        when(servletContext.getInitParameter(NUMBER_OF_CLIENT_WINDOWS_PARAM_NAME)).thenReturn(value);
        ExternalContext externalContext = mock(ExternalContext.class);
        when(externalContext.getContext()).thenReturn(servletContext);
        FacesContext facesContext = mock(FacesContext.class);
        when(facesContext.getExternalContext()).thenReturn(externalContext);
        return ClientWindowScopeContextManager.getNumberOfClientWindows(facesContext);
    }

}

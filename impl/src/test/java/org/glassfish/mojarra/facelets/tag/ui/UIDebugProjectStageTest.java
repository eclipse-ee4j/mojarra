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

package org.glassfish.mojarra.facelets.tag.ui;

import static jakarta.faces.application.ProjectStage.Development;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;

import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;

import org.junit.jupiter.api.Test;

/**
 * <code>ui:debug</code> only works when the project stage is Development.
 */
class UIDebugProjectStageTest {

    @Test
    void rendersNothingOutsideDevelopment() throws Exception {
        FacesContext context = mock(FacesContext.class);

        new UIDebug().encodeBegin(context);

        verify(context).isProjectStage(Development);
        verify(context, never()).getResponseWriter();
    }

    @Test
    void servesNoDebugOutputOutsideDevelopment() {
        ExternalContext externalContext = mock(ExternalContext.class);
        when(externalContext.getRequestParameterMap()).thenReturn(Map.of("facelets.ui.DebugOutput", "1"));
        FacesContext context = mock(FacesContext.class);
        when(context.getExternalContext()).thenReturn(externalContext);

        assertFalse(UIDebug.debugRequest(context));
        verify(externalContext, never()).getResponse();
    }

}

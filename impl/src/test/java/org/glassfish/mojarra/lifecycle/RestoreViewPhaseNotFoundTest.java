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

package org.glassfish.mojarra.lifecycle;

import static jakarta.servlet.http.HttpServletResponse.SC_NOT_FOUND;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.HashMap;

import jakarta.faces.application.Application;
import jakarta.faces.application.ViewHandler;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;

import org.glassfish.mojarra.application.view.ViewHandlingStrategyNotFoundException;
import org.junit.jupiter.api.Test;

/**
 * A request for a view id which no view declaration language handles, such as a prefix mapped request for a text file, is answered with 404 Not Found.
 */
class RestoreViewPhaseNotFoundTest {

    @Test
    void restoreViewSendsNotFoundWhenNoViewDeclarationLanguageHandlesViewId() throws Exception {
        ExternalContext externalContext = mock(ExternalContext.class);
        when(externalContext.getRequestMap()).thenReturn(new HashMap<>());
        when(externalContext.getRequestPathInfo()).thenReturn("/file.txt");
        ViewHandler viewHandler = mock(ViewHandler.class);
        when(viewHandler.deriveLogicalViewId(any(), anyString())).thenAnswer(invocation -> invocation.getArgument(1));
        when(viewHandler.getViewDeclarationLanguage(any(), anyString())).thenThrow(new ViewHandlingStrategyNotFoundException("/file.txt"));
        Application application = mock(Application.class);
        when(application.getViewHandler()).thenReturn(viewHandler);
        FacesContext context = mock(FacesContext.class);
        when(context.getExternalContext()).thenReturn(externalContext);
        when(context.getApplication()).thenReturn(application);

        new RestoreViewPhase().execute(context);

        verify(externalContext).responseSendError(SC_NOT_FOUND, null);
        verify(context).responseComplete();
    }

}

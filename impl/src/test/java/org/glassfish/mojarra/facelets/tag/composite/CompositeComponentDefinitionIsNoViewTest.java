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

package org.glassfish.mojarra.facelets.tag.composite;

import static jakarta.servlet.http.HttpServletResponse.SC_NOT_FOUND;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.faces.application.Resource;
import jakarta.faces.component.UIComponent;
import jakarta.faces.component.UINamingContainer;
import jakarta.faces.component.UIPanel;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A composite component definition is applied only into a composite component. A request for the definition file as a view of its own is answered with 404 Not
 * Found, once, and the definition is not applied.
 */
class CompositeComponentDefinitionIsNoViewTest {

    private FacesContext context;
    private ExternalContext externalContext;

    @BeforeEach
    void setUp() {
        externalContext = mock(ExternalContext.class);
        context = mock(FacesContext.class);
        when(context.getExternalContext()).thenReturn(externalContext);
    }

    @Test
    void definitionInViewRootIsNotFound() throws Exception {
        assertFalse(InterfaceHandler.ensureAppliedIntoCompositeComponent(context, new UIViewRoot()));

        verify(externalContext).responseSendError(SC_NOT_FOUND, null);
        verify(context).responseComplete();
    }

    @Test
    void definitionInViewRootAfterCompletedResponseSendsNothing() throws Exception {
        when(context.getResponseComplete()).thenReturn(true);

        assertFalse(InterfaceHandler.ensureAppliedIntoCompositeComponent(context, new UIViewRoot()));

        verify(externalContext, never()).responseSendError(anyInt(), any());
    }

    @Test
    void definitionInCompositeComponentIsApplied() throws Exception {
        UINamingContainer compositeComponent = new UINamingContainer();
        compositeComponent.getAttributes().put(Resource.COMPONENT_RESOURCE_KEY, mock(Resource.class));
        UIPanel facet = new UIPanel();
        compositeComponent.getFacets().put(UIComponent.COMPOSITE_FACET_NAME, facet);

        assertTrue(InterfaceHandler.ensureAppliedIntoCompositeComponent(context, facet));

        verify(externalContext, never()).responseSendError(anyInt(), any());
    }

}

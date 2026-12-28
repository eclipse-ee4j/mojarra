/*
 * Copyright (c) 2026 Contributors to Eclipse Foundation.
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

package org.glassfish.mojarra.application.view;

import static jakarta.servlet.http.MappingMatch.DEFAULT;
import static jakarta.servlet.http.MappingMatch.PATH;
import static org.junit.jupiter.api.Assertions.assertEquals;

import jakarta.faces.FactoryFinder;

import org.glassfish.mojarra.junit.JUnitFacesTestCaseBase;
import org.glassfish.mojarra.mock.MockFacesMappingSupport;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * On a prefix mapped request, deriving the view id removes the prefix mapping only as a whole path segment.
 */
public class MultiViewHandlerPrefixMappingTest extends JUnitFacesTestCaseBase {

    private MultiViewHandler viewHandler;

    @Override
    @BeforeEach
    public void setUp() throws Exception {
        super.setUp();
        FactoryFinder.setFactory(FactoryFinder.VIEW_DECLARATION_LANGUAGE_FACTORY, ViewDeclarationLanguageFactoryImpl.class.getName());
        viewHandler = new MultiViewHandler();
        request = MockFacesMappingSupport.request("/app", MockFacesMappingSupport.mapping(PATH, "/faces/*", "page"), session);
        externalContext = MockFacesMappingSupport.externalContext(servletContext, request, response);
        facesContext.setExternalContext(externalContext);
        MockFacesMappingSupport.setFacesServletMappings(servletContext, "/faces/*");
    }

    @Test
    public void prefixMappingFollowedByOtherCharactersIsKept() {
        assertEquals("/facesadmin/page.xhtml", viewHandler.deriveLogicalViewId(facesContext, "/facesadmin/page.xhtml"));
        assertEquals("/facesWEB-INF/page.xhtml", viewHandler.deriveLogicalViewId(facesContext, "/facesWEB-INF/page.xhtml"));
    }

    @Test
    public void prefixMappingAloneIsKept() {
        assertEquals("/faces", viewHandler.deriveLogicalViewId(facesContext, "/faces"));
    }

    @Test
    public void prefixMappingAsPathSegmentIsRemoved() {
        assertEquals("/page.xhtml", viewHandler.deriveLogicalViewId(facesContext, "/faces/page.xhtml"));
    }

    @Test
    public void prefixMappingIsRemovedOnlyOnce() {
        assertEquals("/faces/page.xhtml", viewHandler.deriveLogicalViewId(facesContext, "/faces/faces/page.xhtml"));
    }

    @Test
    public void defaultMappingKeepsViewId() {
        request = MockFacesMappingSupport.request("/app", MockFacesMappingSupport.mapping(DEFAULT, "/", ""), session);
        externalContext = MockFacesMappingSupport.externalContext(servletContext, request, response);
        facesContext.setExternalContext(externalContext);
        MockFacesMappingSupport.setFacesServletMappings(servletContext, "/");

        assertEquals("/page.xhtml", viewHandler.deriveLogicalViewId(facesContext, "/page.xhtml"));
    }

}

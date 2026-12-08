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

package org.glassfish.mojarra.webapp;

import static org.junit.jupiter.api.Assertions.assertEquals;

import jakarta.faces.FactoryFinder;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.render.RenderKitFactory;
import jakarta.faces.webapp.FacesServlet;
import jakarta.servlet.http.HttpServletResponse;

import org.glassfish.mojarra.junit.JUnitFacesTestCaseBase;
import org.glassfish.mojarra.mock.MockRenderKit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A prefix mapped request whose path info starts with the prefix mapping again is answered with 404, so that no view renders under a path the container did not
 * match its security constraints against.
 */
public class FacesServletRepeatedPrefixMappingTest extends JUnitFacesTestCaseBase {

    private FacesServlet servlet;

    @Override
    @BeforeEach
    public void setUp() throws Exception {
        super.setUp();
        UIViewRoot root = facesContext.getApplication().getViewHandler().createView(facesContext, null);
        root.setViewId("/viewId");
        facesContext.setViewRoot(root);
        RenderKitFactory renderKitFactory = (RenderKitFactory) FactoryFinder.getFactory(FactoryFinder.RENDER_KIT_FACTORY);

        try {
            renderKitFactory.addRenderKit(RenderKitFactory.HTML_BASIC_RENDER_KIT, new MockRenderKit());
        }
        catch (IllegalArgumentException e) {
            // Already added by an earlier test.
        }

        servlet = new FacesServlet();
        servlet.init(config);
    }

    @Test
    public void repeatedPrefixMappingIsNotFound() throws Exception {
        assertEquals(HttpServletResponse.SC_NOT_FOUND, statusOf("/faces", "/faces/admin/page.xhtml"));
        assertEquals(HttpServletResponse.SC_NOT_FOUND, statusOf("/faces", "/faces/faces/admin/page.xhtml"));
        assertEquals(HttpServletResponse.SC_NOT_FOUND, statusOf("/jsf", "/jsf/admin/page.xhtml"));
        assertEquals(HttpServletResponse.SC_NOT_FOUND, statusOf("/a/b", "/a/b/page.xhtml"));
    }

    @Test
    public void otherPathInfoIsProcessed() throws Exception {
        assertEquals(HttpServletResponse.SC_OK, statusOf("/faces", "/admin/page.xhtml"));
        assertEquals(HttpServletResponse.SC_OK, statusOf("/faces", "/facesadmin/page.xhtml"));
        assertEquals(HttpServletResponse.SC_OK, statusOf("/faces", "/faces"));
    }

    @Test
    public void requestWithoutPathInfoIsProcessed() throws Exception {
        assertEquals(HttpServletResponse.SC_OK, statusOf("/faces/faces/admin/page.xhtml", null));
        assertEquals(HttpServletResponse.SC_OK, statusOf("/faces", null));
    }

    @Test
    public void contextRootPrefixMappingIsProcessed() throws Exception {
        assertEquals(HttpServletResponse.SC_OK, statusOf("", "/admin/page.xhtml"));
    }

    private int statusOf(String servletPath, String pathInfo) throws Exception {
        response.setStatus(HttpServletResponse.SC_OK);
        request.setMethod("GET");
        request.setPathElements("/app", servletPath, pathInfo, "");
        servlet.service(request, response);
        return response.getStatus();
    }

}

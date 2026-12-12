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

package org.glassfish.mojarra.renderkit;

import static org.glassfish.mojarra.renderkit.RenderKitUtils.PredefinedPostbackParameter.VIEW_STATE_PARAM;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.lang.reflect.Field;
import java.util.Map;

import jakarta.faces.application.ProjectStage;
import jakarta.faces.component.UIViewRoot;

import org.glassfish.mojarra.config.WebConfiguration;
import org.glassfish.mojarra.junit.JUnitFacesTestCaseBase;
import org.glassfish.mojarra.mock.MockApplication;
import org.glassfish.mojarra.mock.MockExternalContext;
import org.glassfish.mojarra.mock.MockFacesContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The client side state is protected whether or not JNDI can be reached. JNDI only supplies an optional configured key, so without it the state is protected by
 * a generated key, and a state which was not protected is never read.
 */
class ClientSideStateHelperWithoutJndiTest extends JUnitFacesTestCaseBase {

    private static final String VIEW_ID = "/view.xhtml";

    @BeforeEach
    @Override
    public void setUp() throws Exception {
        super.setUp();
        MockExternalContext sessionAwareContext = new MockExternalContext(servletContext, request, response) {

            @Override
            public Object getSession(boolean create) {
                return session;
            }

        };
        externalContext = sessionAwareContext;
        facesContext = new MockFacesContext(sessionAwareContext, lifecycle);
        facesContext.setApplication(new MockApplication() {

            @Override
            public ProjectStage getProjectStage() {
                return ProjectStage.Production;
            }

        });
        servletContext.removeAttribute(WebConfiguration.class.getName());
        servletContext.addInitParameter("org.glassfish.mojarra.compressViewState", "false");
        UIViewRoot root = new UIViewRoot();
        root.setViewId(VIEW_ID);
        facesContext.setViewRoot(root);
    }

    @Test
    void aStateWhichWasNotProtectedIsNotRead() throws Exception {
        ClientSideStateHelper helper = withoutJndi(ClientSideStateHelper::new);
        postViewState(unprotectedState(Map.of("forged", "forged-state".repeat(10))));

        assertNull(withoutJndi(() -> helper.getState(facesContext, VIEW_ID)));
    }

    @Test
    void aStateWhichIsNotBase64IsNotRead() throws Exception {
        ClientSideStateHelper helper = withoutJndi(ClientSideStateHelper::new);
        postViewState("!!!x");

        assertNull(withoutJndi(() -> helper.getState(facesContext, VIEW_ID)));
    }

    @Test
    void aStateWhichWasProtectedIsRead() throws Exception {
        ClientSideStateHelper helper = withoutJndi(ClientSideStateHelper::new);
        StringBuilder out = new StringBuilder();
        withoutJndi(() -> {
            helper.writeState(facesContext, Map.of("id", "state"), out);
            return null;
        });
        postViewState(out.toString());

        Object state = withoutJndi(() -> helper.getState(facesContext, VIEW_ID));

        assertNotNull(state);
        assertEquals(Map.of("id", "state"), state);
    }

    private void postViewState(String value) {
        externalContext.setRequestParameterMap(Map.of(VIEW_STATE_PARAM.getName(facesContext), value));
    }

    /**
     * Returns the given state written as an unprotected client side state would be, which a helper without guard reads.
     */
    private String unprotectedState(Map<String, Object> state) throws Exception {
        ClientSideStateHelper helper = new ClientSideStateHelper();
        Field guard = ClientSideStateHelper.class.getDeclaredField("guard");
        guard.setAccessible(true);
        guard.set(helper, null);
        StringBuilder out = new StringBuilder();
        helper.writeState(facesContext, state, out);
        postViewState(out.toString());
        assertEquals(state, helper.getState(facesContext, VIEW_ID));
        return out.toString();
    }

    /**
     * Runs the given action with a context class loader which does not offer <code>javax.naming</code>, which is how Mojarra tells whether JNDI can be reached.
     */
    private static <T> T withoutJndi(Action<T> action) throws Exception {
        Thread thread = Thread.currentThread();
        ClassLoader original = thread.getContextClassLoader();
        thread.setContextClassLoader(new ClassLoader(original) {

            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.startsWith("javax.naming.")) {
                    throw new ClassNotFoundException(name);
                }
                return super.loadClass(name, resolve);
            }

        });

        try {
            return action.run();
        }
        finally {
            thread.setContextClassLoader(original);
        }
    }

    @FunctionalInterface
    private interface Action<T> {

        T run() throws Exception;

    }

}

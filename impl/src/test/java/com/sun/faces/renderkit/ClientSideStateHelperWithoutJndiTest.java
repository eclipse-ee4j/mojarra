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

package com.sun.faces.renderkit;

import static com.sun.faces.renderkit.RenderKitUtils.PredefinedPostbackParameter.VIEW_STATE_PARAM;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.ByteArrayOutputStream;
import java.io.ObjectOutputStream;
import java.util.Base64;
import java.util.Map;
import java.util.Objects;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.faces.config.WebConfiguration;
import com.sun.faces.junit.JUnitFacesTestCaseBase;
import com.sun.faces.mock.MockApplication;
import com.sun.faces.mock.MockExternalContext;
import com.sun.faces.mock.MockFacesContext;

import jakarta.faces.application.ProjectStage;
import jakarta.faces.component.UIViewRoot;

/**
 * The client side state is protected whether or not JNDI can be reached. JNDI only supplies an optional configured key, so without it the state is protected
 * by a generated key, and a state which was not protected is never read.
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
        servletContext.addInitParameter("com.sun.faces.compressViewState", "false");
        UIViewRoot root = new UIViewRoot();
        root.setViewId(VIEW_ID);
        facesContext.setViewRoot(root);
    }

    @Test
    void aStateWhichWasNotProtectedIsNotRead() throws Exception {
        ClientSideStateHelper helper = withoutJndi(ClientSideStateHelper::new);
        postViewState(plainState("forged-structure", "forged-state".repeat(10)));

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
            helper.writeState(facesContext, new Object[] { "structure", "state" }, out);
            return null;
        });
        postViewState(out.toString());

        Object state = withoutJndi(() -> helper.getState(facesContext, VIEW_ID));

        assertNotNull(state);
        assertArrayEquals(new Object[] { "structure", "state" }, (Object[]) state);
    }

    private void postViewState(String value) {
        externalContext.setRequestParameterMap(Map.of(VIEW_STATE_PARAM.getName(facesContext), value));
    }

    private static String plainState(Object structure, Object state) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();

        try (ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeInt(Objects.hashCode(VIEW_ID));
            out.writeObject(structure);
            out.writeObject(state);
        }

        return Base64.getEncoder().encodeToString(bytes.toByteArray());
    }

    /**
     * Runs the given action with a context class loader which does not offer <code>javax.naming</code>, which is how Mojarra tells whether JNDI can be
     * reached.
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

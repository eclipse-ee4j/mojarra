/*
 * Copyright (c) 2021, 2026 Contributors to the Eclipse Foundation.
 * Copyright (c) 1997, 2020 Oracle and/or its affiliates. All rights reserved.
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

package org.glassfish.mojarra.renderkit.html_basic;

import java.io.IOException;

import jakarta.faces.component.Doctype;
import jakarta.faces.component.UIComponent;
import jakarta.faces.context.FacesContext;
import jakarta.faces.context.ResponseWriter;
import jakarta.faces.render.Renderer;

public class DoctypeRenderer extends Renderer<UIComponent> {

    @Override
    public void decode(FacesContext context, UIComponent component) {
        // no-op
    }

    @Override
    public void encodeBegin(FacesContext context, UIComponent component) throws IOException {
        ResponseWriter writer = context.getResponseWriter();
        writer.append(toString((Doctype) component));
    }

    @Override
    public void encodeChildren(FacesContext context, UIComponent component) throws IOException {
        // no-op
    }

    @Override
    public void encodeEnd(FacesContext context, UIComponent component) throws IOException {
        context.getResponseWriter();
    }

    /**
     * Returns the doctype declaration of the given doctype.
     *
     * @param doctype the doctype
     * @return the doctype declaration
     * @throws IllegalArgumentException when the root element, public or system identifier contains a character which could end the declaration or its quoted
     * identifier, as a doctype declaration cannot escape it
     */
    public static String toString(Doctype doctype) {
        requireDoctypeSafe("rootElement", doctype.getRootElement());
        requireDoctypeSafe("public", doctype.getPublic());
        requireDoctypeSafe("system", doctype.getSystem());
        StringBuilder stringBuilder = new StringBuilder(64);
        stringBuilder.append("<!DOCTYPE ").append(doctype.getRootElement());

        if (doctype.getPublic() != null) {
            stringBuilder.append(" PUBLIC \"").append(doctype.getPublic()).append("\"");
        }

        if (doctype.getSystem() != null) {
            if (doctype.getPublic() == null) {
                stringBuilder.append(" SYSTEM");
            }

            stringBuilder.append(" \"").append(doctype.getSystem()).append("\"");
        }

        stringBuilder.append(">");
        return stringBuilder.toString();
    }

    private static void requireDoctypeSafe(String attribute, String value) {
        if (value == null) {
            return;
        }

        for (int i = 0; i < value.length(); i++) {
            switch (value.charAt(i)) {
                case '<' :
                case '>' :
                case '"' :
                    throw new IllegalArgumentException("Doctype " + attribute + " must not contain <, > or \"");
                default :
                    break;
            }
        }
    }

}

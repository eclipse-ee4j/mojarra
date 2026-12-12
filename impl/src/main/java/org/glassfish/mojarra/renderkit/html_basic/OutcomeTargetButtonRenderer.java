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

import jakarta.faces.application.NavigationCase;
import jakarta.faces.component.UIComponent;
import jakarta.faces.component.html.HtmlEvents.HtmlElementEvent;
import jakarta.faces.component.html.HtmlOutcomeTargetButton;
import jakarta.faces.context.FacesContext;
import jakarta.faces.context.ResponseWriter;

import org.glassfish.mojarra.RIConstants;
import org.glassfish.mojarra.renderkit.AttributeManager;
import org.glassfish.mojarra.renderkit.Attributes;
import org.glassfish.mojarra.renderkit.RenderKitUtils;
import org.glassfish.mojarra.util.MessageUtils;
import org.glassfish.mojarra.util.Util;

public class OutcomeTargetButtonRenderer extends OutcomeTargetRenderer {

    private static final Attributes ATTRIBUTES = AttributeManager.getAttributes(AttributeManager.Key.OUTCOMETARGETBUTTON);

    // --------------------------------------------------- Methods from Renderer

    @Override
    public void encodeBegin(FacesContext context, UIComponent component) throws IOException {

        rendererParamsNotNull(context, component);
        if (!shouldEncode(component)) {
            return;
        }

        ResponseWriter writer = context.getResponseWriter();
        assert writer != null;

        writer.startElement("input", component);
        writeIdAttributeIfNecessary(context, writer, component);

        String imageSrc = component instanceof HtmlOutcomeTargetButton button
            ? button.getImage()
            : (String) component.getAttributes().get("image");
        if (imageSrc != null) {
            writer.writeAttribute("type", "image", "type");
            writer.writeURIAttribute("src", RenderKitUtils.getImageSource(context, component, "image"), "image");

            String alt = (String) RenderKitUtils.getAttributeIfSet(component, "alt");
            if (alt == null) {
                writer.writeAttribute("alt", alt, "alt");
            }
            else if (writer.getContentType().equals(RIConstants.XHTML_CONTENT_TYPE)) {
                writer.writeAttribute("alt", "", "alt"); // write out an empty alt as it is required by HTML spec.
            }
        }
        else {
            writer.writeAttribute("type", "button", "type");
        }

        String label = getLabel(component);

        // value should be used even for image type for accessibility (e.g., images disabled in browser)
        writer.writeAttribute("value", label, "value");

        String styleClass = (String) RenderKitUtils.getAttributeIfSet(component, "styleClass");
        if (styleClass != null && styleClass.length() > 0) {
            writer.writeAttribute("class", styleClass, "styleClass");
        }

        renderPassThruAttributes(context, writer, component, ATTRIBUTES, null);

        boolean disabled = component instanceof HtmlOutcomeTargetButton button ? button.isDisabled() : Util.componentIsDisabled(component);
        if (!disabled) {
            NavigationCase navCase = getNavigationCase(context, component);

            if (navCase == null) {
                // QUESTION should this only be added in development mode?
                label += MessageUtils.getExceptionMessageString(MessageUtils.OUTCOME_TARGET_BUTTON_NO_MATCH);
                writer.writeAttribute("disabled", "true", "disabled");
            }
        }

        if (component.getChildCount() == 0) {
            writer.endElement("input");
        }

    }

    @Override
    public void encodeEnd(FacesContext context, UIComponent component) throws IOException {

        rendererParamsNotNull(context, component);

        if (component.getChildCount() > 0) {
            context.getResponseWriter().endElement("input");
        }

        boolean disabled = component instanceof HtmlOutcomeTargetButton button ? button.isDisabled() : Util.componentIsDisabled(component);
        if (!disabled) {
            NavigationCase navCase = getNavigationCase(context, component);

            if (navCase != null) {
                String hrefVal = getEncodedTargetURL(context, component, navCase);
                hrefVal += getFragment(component);
                RenderKitUtils.addEventListener(context, component, HtmlElementEvent.click.name(), getOnclick(component, hrefVal));
            }
        }

        RenderKitUtils.flushPendingBehaviorEventListeners(context, component, null);
    }

    // ------------------------------------------------------- Protected Methods

    protected String getOnclick(UIComponent component, String targetURI) {

        StringBuilder onclick = new StringBuilder();
        String userOnclick = (String) RenderKitUtils.getAttributeIfSet(component, "onclick");

        if (userOnclick != null) {
            onclick.append(userOnclick.trim());
            if (onclick.length() > 0 && onclick.charAt(onclick.length() - 1) != ';') {
                onclick.append("; ");
            }
        }

        if (targetURI != null) {
            onclick.append("window.location.href=");
            RenderKitUtils.appendQuotedValue(onclick, targetURI);
            onclick.append("; ");
        }

        return onclick.append("return false;").toString();

    }

}

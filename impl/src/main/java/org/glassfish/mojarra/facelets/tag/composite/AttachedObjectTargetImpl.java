/*
 * Copyright (c) 2021 Contributors to the Eclipse Foundation.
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

package org.glassfish.mojarra.facelets.tag.composite;

import java.util.ArrayList;
import java.util.List;

import jakarta.el.ValueExpression;
import jakarta.faces.component.UIComponent;
import jakarta.faces.component.UINamingContainer;
import jakarta.faces.context.FacesContext;
import jakarta.faces.view.AttachedObjectTarget;

import org.glassfish.mojarra.util.Util;

public class AttachedObjectTargetImpl implements AttachedObjectTarget {

    private String name = null;

    @Override
    public String getName() {
        return name;
    }

    void setName(String name) {
        this.name = name;
    }

    @Override
    public List<UIComponent> getTargets(UIComponent topLevelComponent) {
        assert null != name;

        List<UIComponent> result;
        FacesContext ctx = FacesContext.getCurrentInstance();
        if (null != targetsList) {
            String targetsListStr = (String) targetsList.getValue(ctx.getELContext());
            String[] targetArray = Util.split(targetsListStr, ' ');
            result = new ArrayList<>(targetArray.length);
            for (int i = 0, len = targetArray.length; i < len; i++) {
                addTarget(result, ctx, topLevelComponent, targetArray[i]);
            }
        }
        else {
            result = new ArrayList<>(1);
            addTarget(result, ctx, topLevelComponent, name);
        }
        return result;

    }

    private ValueExpression targetsList;

    void setTargetsList(ValueExpression targetsList) {
        this.targetsList = targetsList;
    }

    ValueExpression getTargetsList() {
        return targetsList;
    }

    /**
     * Finds the component which the given target ID, relative to the given composite component, refers to. When the target ID equals or starts with the ID of
     * the composite component itself, then a component with that ID inside the composite component takes precedence over the composite component itself.
     *
     * @param ctx the involved faces context
     * @param topLevelComponent the composite component
     * @param targetId the target ID, relative to the composite component
     * @return the target component, or <code>null</code> when there is none. It can be the composite component itself, e.g. when the target ID equals its ID
     * and no component inside it has that ID.
     */
    public static UIComponent findTarget(FacesContext ctx, UIComponent topLevelComponent, String targetId) {
        UIComponent target = startsWithId(ctx, targetId, topLevelComponent.getId()) ? findInnerTarget(ctx, topLevelComponent, targetId) : null;
        return target != null ? target : topLevelComponent.findComponent(targetId);
    }

    // Helpers

    private static void addTarget(List<UIComponent> result, FacesContext ctx, UIComponent topLevelComponent, String targetId) {
        // Retargeting an attached object to the composite component by its own ID would retarget it again, endlessly.
        UIComponent comp = targetId.equals(topLevelComponent.getId())
            ? findInnerTarget(ctx, topLevelComponent, targetId)
            : findTarget(ctx, topLevelComponent, targetId);

        if (comp != null) {
            result.add(comp);
        }
    }

    private static UIComponent findInnerTarget(FacesContext ctx, UIComponent topLevelComponent, String targetId) {
        try {
            return topLevelComponent.findComponent(topLevelComponent.getId() + UINamingContainer.getSeparatorChar(ctx) + targetId);
        }
        catch (IllegalArgumentException ignore) {
            // An intermediate ID is not of a naming container, so the target is not inside a component with that ID.
            return null;
        }
    }

    private static boolean startsWithId(FacesContext ctx, String targetId, String id) {
        return id != null && targetId.startsWith(id)
            && (targetId.length() == id.length() || targetId.charAt(id.length()) == UINamingContainer.getSeparatorChar(ctx));
    }

}

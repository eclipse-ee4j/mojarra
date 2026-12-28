/*
 * Copyright (c) Contributors to Eclipse Foundation.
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;

import jakarta.el.ValueExpression;
import jakarta.faces.component.UIComponent;
import jakarta.faces.component.UIInput;
import jakarta.faces.component.UINamingContainer;
import jakarta.faces.component.UIPanel;

import org.glassfish.mojarra.junit.JUnitFacesTestCaseBase;
import org.junit.jupiter.api.Test;

/**
 * A target whose first ID is the ID of the composite component itself is relative to the composite component when no naming container inside it has that ID.
 *
 * @see <a href="https://github.com/eclipse-ee4j/mojarra/issues/6253">issue 6253</a>
 */
class AttachedObjectTargetImplTest extends JUnitFacesTestCaseBase {

    @Test
    void firstIdIsOfCompositeComponentItself() {
        UIComponent compositeComponent = withId(new UINamingContainer(), "composite");
        UIComponent input = withId(new UIInput(), "input");
        compositeComponent.getChildren().add(input);

        assertEquals(List.of(input), getTargets(compositeComponent, "composite:input"));
    }

    @Test
    void firstIdIsAlsoOfInnerComponentWhichIsNoNamingContainer() {
        UIComponent compositeComponent = withId(new UINamingContainer(), "container");
        UIComponent panel = withId(new UIPanel(), "container");
        UIComponent input = withId(new UIInput(), "input");
        compositeComponent.getChildren().add(panel);
        panel.getChildren().add(input);

        assertEquals(List.of(input), getTargets(compositeComponent, "container:input"));
    }

    private static List<UIComponent> getTargets(UIComponent compositeComponent, String targets) {
        ValueExpression targetsList = mock(ValueExpression.class);
        when(targetsList.getValue(any())).thenReturn(targets);
        AttachedObjectTargetImpl target = new AttachedObjectTargetImpl();
        target.setName("name");
        target.setTargetsList(targetsList);
        return target.getTargets(compositeComponent);
    }

    private static UIComponent withId(UIComponent component, String id) {
        component.setId(id);
        return component;
    }

}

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

package org.glassfish.mojarra.facelets.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import jakarta.faces.FactoryFinder;
import jakarta.faces.component.UIForm;
import jakarta.faces.component.UIOutput;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.component.visit.VisitContext;
import jakarta.faces.component.visit.VisitHint;
import jakarta.faces.component.visit.VisitResult;

import org.glassfish.mojarra.junit.JUnitFacesTestCaseBase;
import org.junit.jupiter.api.Test;

/**
 * A visit, such as the one of an ajax execute or render, and {@code invokeOnComponent} reach exactly the rows which {@link UIRepeat} renders: those within
 * <code>offset</code>, <code>size</code> (counted from <code>offset</code>), <code>begin</code>, <code>end</code> and <code>step</code>.
 */
class UIRepeatIterationWindowTest extends JUnitFacesTestCaseBase {

    private static final List<String> ROWS = List.of("row0", "row1", "row2", "row3", "row4", "row5", "row6", "row7");

    private UIViewRoot root;
    private UIRepeat repeat;

    private void buildView() {
        FactoryFinder.setFactory(FactoryFinder.VISIT_CONTEXT_FACTORY, "org.glassfish.mojarra.component.visit.VisitContextFactoryImpl");
        root = new UIViewRoot();
        root.setViewId("/page.xhtml");
        facesContext.setViewRoot(root);
        UIForm form = new UIForm();
        form.setId("f");
        form.setRendererType(null);
        root.getChildren().add(form);
        repeat = new UIRepeat();
        repeat.setId("r");
        repeat.setRendererType(null);
        repeat.setVar("item");
        repeat.setValue(ROWS);
        UIOutput output = new UIOutput();
        output.setId("o");
        output.setRendererType(null);
        output.setValueExpression("value", application.getExpressionFactory().createValueExpression(facesContext.getELContext(), "#{item}", Object.class));
        repeat.getChildren().add(output);
        form.getChildren().add(repeat);
    }

    private List<Object> visit(String clientId) {
        List<Object> visited = new ArrayList<>();
        VisitContext context = VisitContext.createVisitContext(facesContext, Set.of(clientId), Set.of(VisitHint.SKIP_UNRENDERED, VisitHint.EXECUTE_LIFECYCLE));
        root.visitTree(context, (visitContext, target) -> {
            visited.add(((UIOutput) target).getValue());
            return VisitResult.COMPLETE;
        });
        return visited;
    }

    private boolean invoke(String clientId) {
        return root.invokeOnComponent(facesContext, clientId, (context, target) -> {
        });
    }

    @Test
    void visitReachesOnlyRowsWithinSize() {
        buildView();
        repeat.setSize(3);

        assertEquals(List.of("row2"), visit("f:r:2:o"));
        assertEquals(List.of(), visit("f:r:7:o"));
    }

    @Test
    void visitReachesOnlyRowsFromOffsetExpression() {
        buildView();
        repeat.setValueExpression("offset", application.getExpressionFactory().createValueExpression(facesContext.getELContext(), "#{4}", Integer.class));

        assertEquals(List.of("row4"), visit("f:r:4:o"));
        assertEquals(List.of(), visit("f:r:1:o"));
    }

    @Test
    void visitReachesOnlyRowsWithinSizeFromOffset() {
        buildView();
        repeat.setOffset(4);
        repeat.setSize(3);

        assertEquals(List.of("row6"), visit("f:r:6:o"));
        assertEquals(List.of(), visit("f:r:7:o"));
        assertEquals(List.of(), visit("f:r:3:o"));
    }

    @Test
    void visitReachesLastRowOfBeginEndRange() {
        buildView();
        repeat.setValue(null);
        repeat.setBegin(1);
        repeat.setEnd(3);

        assertEquals(List.of(3), visit("f:r:2:o"));
        assertEquals(List.of(), visit("f:r:3:o"));
    }

    @Test
    void fullVisitReachesEachRowOnce() {
        buildView();
        List<Object> visited = new ArrayList<>();

        root.visitTree(VisitContext.createVisitContext(facesContext), (visitContext, target) -> {
            if (target instanceof UIOutput) {
                visited.add(((UIOutput) target).getValue());
            }
            return VisitResult.ACCEPT;
        });

        assertEquals(ROWS, visited);
    }

    @Test
    void fullVisitWithStepReachesEachRowOnce() {
        buildView();
        repeat.setStep(2);
        List<Object> visited = new ArrayList<>();

        root.visitTree(VisitContext.createVisitContext(facesContext), (visitContext, target) -> {
            if (target instanceof UIOutput) {
                visited.add(((UIOutput) target).getValue());
            }
            return VisitResult.ACCEPT;
        });

        assertEquals(List.of("row0", "row2", "row4", "row6"), visited);
    }

    @Test
    void invokeOnComponentReachesOnlyRowsWithinIterationWindow() {
        buildView();
        repeat.setSize(3);
        assertTrue(invoke("f:r:2:o"));
        assertFalse(invoke("f:r:7:o"));

        buildView();
        repeat.setOffset(4);
        assertTrue(invoke("f:r:4:o"));
        assertFalse(invoke("f:r:1:o"));

        buildView();
        repeat.setStep(2);
        assertTrue(invoke("f:r:2:o"));
        assertFalse(invoke("f:r:3:o"));
    }

}

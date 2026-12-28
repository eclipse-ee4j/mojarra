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

package org.eclipse.mojarra.test.spec2313;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.eclipse.mojarra.test.base.BaseIT;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.FindBy;

/**
 * A visit of a UIData skips a column which does not satisfy the visit hints, together with its facets and its children in
 * every row: an unrendered column with SKIP_UNRENDERED, and a transient column with SKIP_TRANSIENT. A visit without hints
 * visits every column.
 *
 * @see <a href="https://github.com/jakartaee/faces/issues/2313">faces issue 2313</a>
 */
class Spec2313IT extends BaseIT {

    @FindBy(id = "visitedWithoutHints")
    private WebElement visitedWithoutHints;

    @FindBy(id = "visitedSkippingUnrendered")
    private WebElement visitedSkippingUnrendered;

    @FindBy(id = "visitedSkippingTransient")
    private WebElement visitedSkippingTransient;

    @Test
    void testVisitSkippingUnrenderedSkipsTheContentOfAnUnrenderedColumn() {
        open("spec2313.xhtml");
        assertEquals("table table:rendered table:renderedHeader table:transient table:transientHeader"
            + " table:0:renderedCell table:0:transientCell table:1:renderedCell table:1:transientCell", visitedSkippingUnrendered.getText());
    }

    @Test
    void testVisitSkippingTransientSkipsTheContentOfATransientColumn() {
        open("spec2313.xhtml");
        assertEquals("table table:unrendered table:unrenderedHeader table:rendered table:renderedHeader"
            + " table:0:unrenderedCell table:0:renderedCell table:1:unrenderedCell table:1:renderedCell", visitedSkippingTransient.getText());
    }

    @Test
    void testVisitWithoutHintsVisitsEveryColumn() {
        open("spec2313.xhtml");
        assertEquals("table table:unrendered table:unrenderedHeader table:rendered table:renderedHeader table:transient table:transientHeader"
            + " table:0:unrenderedCell table:0:renderedCell table:0:transientCell"
            + " table:1:unrenderedCell table:1:renderedCell table:1:transientCell", visitedWithoutHints.getText());
    }
}

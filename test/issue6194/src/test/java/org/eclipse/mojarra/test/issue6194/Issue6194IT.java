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
package org.eclipse.mojarra.test.issue6194;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.eclipse.mojarra.test.base.BaseIT;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;

/**
 * Each row which a c:if inside a c:forEach admits renders its own item, also after a postback changed which rows it
 * admits, also in a nested c:forEach of which the c:if admits only some enclosing rows, also when each row is
 * included, also when sibling nested c:forEach in one enclosing row include the same file, and also when one row
 * includes a file on both sides of a nested c:forEach including it too. A file included after a tag which decides at
 * build time whether it includes it keeps its components.
 *
 * @see <a href="https://github.com/eclipse-ee4j/mojarra/issues/6194">issue 6194</a>
 * @see <a href="https://github.com/eclipse-ee4j/mojarra/issues/6199">issue 6199</a>
 */
class Issue6194IT extends BaseIT {

    private static final String ALL_ROWS = "[1][2][3][4][5][6]";

    private static final String EVEN_ROWS = "[2][4][6]";

    private static final String ROWS_OF_LAST_GROUPS = "[3][4][5][6]";

    private static final String SIBLING_ROWS = "[1][2][1][2][3][4][3][4][5][6][5][6]";

    private static final String SIBLING_ROWS_OF_LAST_GROUPS = "[3][4][3][4][5][6][5][6]";

    private static final String AROUND_ROWS = "[1][1][2][2][3][3][4][4][5][5][6][6]";

    private static final String AROUND_ROWS_OF_LAST_GROUPS = "[3][3][4][4][5][5][6][6]";

    /**
     * The rows follow the c:if after each ajax postback which toggles it.
     */
    @Test
    void testRowsFollowCondition() {
        open("rows.xhtml");
        assertRows(ALL_ROWS);

        guardAjax(browser.findElement(By.id("form:evenOnly"))::click);
        assertRows(EVEN_ROWS);

        guardAjax(browser.findElement(By.id("form:evenOnly"))::click);
        assertRows(ALL_ROWS);

        guardAjax(browser.findElement(By.id("form:evenOnly"))::click);
        assertRows(EVEN_ROWS);
    }

    /**
     * The rows of a nested c:forEach follow the c:if around it after each ajax postback which toggles it.
     */
    @Test
    void testNestedRowsFollowCondition() {
        open("nested.xhtml");
        assertRows(ALL_ROWS);

        guardAjax(browser.findElement(By.id("form:skipFirstGroup"))::click);
        assertRows(ROWS_OF_LAST_GROUPS);

        guardAjax(browser.findElement(By.id("form:skipFirstGroup"))::click);
        assertRows(ALL_ROWS);

        guardAjax(browser.findElement(By.id("form:skipFirstGroup"))::click);
        assertRows(ROWS_OF_LAST_GROUPS);
    }

    /**
     * The included rows follow the c:if after each ajax postback which toggles it, and the build preceding Render
     * Response creates anew only the rows the c:if admits again.
     */
    @Test
    void testIncludedRowsFollowCondition() {
        open("included.xhtml");
        assertRows(ALL_ROWS);

        guardAjax(browser.findElement(By.id("form:evenOnly"))::click);
        assertRows(EVEN_ROWS);
        assertCreated("[]");

        guardAjax(browser.findElement(By.id("form:evenOnly"))::click);
        assertRows(ALL_ROWS);
        assertCreated("[1, 3, 5]");

        guardAjax(browser.findElement(By.id("form:evenOnly"))::click);
        assertRows(EVEN_ROWS);
        assertCreated("[]");
    }

    /**
     * Sibling nested c:forEach which include the same file in one enclosing row generate distinct ids, their rows
     * follow the c:if around them after each ajax postback which toggles it, and the build preceding Render Response
     * creates anew only the rows the c:if admits again.
     */
    @Test
    void testSiblingRowsIncludingTheSameFileFollowCondition() {
        open("siblings.xhtml");
        assertRows(SIBLING_ROWS);

        guardAjax(browser.findElement(By.id("form:skipFirstGroup"))::click);
        assertRows(SIBLING_ROWS_OF_LAST_GROUPS);
        assertCreated("[]");

        guardAjax(browser.findElement(By.id("form:skipFirstGroup"))::click);
        assertRows(SIBLING_ROWS);
        assertCreated("[1, 2, 1, 2]");

        guardAjax(browser.findElement(By.id("form:skipFirstGroup"))::click);
        assertRows(SIBLING_ROWS_OF_LAST_GROUPS);
        assertCreated("[]");
    }

    /**
     * A file included on both sides of a nested c:forEach which includes it too generates distinct ids, its rows follow
     * the c:if around them after each ajax postback which toggles it, and the build preceding Render Response creates
     * anew only the rows the c:if admits again.
     */
    @Test
    void testRowsAroundNestedIncludesFollowCondition() {
        open("around.xhtml");
        assertRows(AROUND_ROWS);

        guardAjax(browser.findElement(By.id("form:skipFirstGroup"))::click);
        assertRows(AROUND_ROWS_OF_LAST_GROUPS);
        assertCreated("[]");

        guardAjax(browser.findElement(By.id("form:skipFirstGroup"))::click);
        assertRows(AROUND_ROWS);
        assertCreated("[1, 1, 2, 2]");

        guardAjax(browser.findElement(By.id("form:skipFirstGroup"))::click);
        assertRows(AROUND_ROWS_OF_LAST_GROUPS);
        assertCreated("[]");
    }

    /**
     * A file included again after an include of it which a c:if admits keeps its components after each ajax postback
     * which toggles the c:if, and the build preceding Render Response creates anew only the include the c:if admits
     * again.
     */
    @Test
    void testIncludeAfterConditionalIncludeKeepsItsComponents() {
        assertSecondKeepsItsComponents("flip.xhtml");
    }

    /**
     * As {@link #testIncludeAfterConditionalIncludeKeepsItsComponents()}, with a c:choose picking the first include.
     */
    @Test
    void testIncludeAfterChosenIncludeKeepsItsComponents() {
        assertSecondKeepsItsComponents("flipchoose.xhtml");
    }

    /**
     * As {@link #testIncludeAfterConditionalIncludeKeepsItsComponents()}, with a dynamic src deciding the first
     * include.
     */
    @Test
    void testIncludeAfterDynamicIncludeKeepsItsComponents() {
        assertSecondKeepsItsComponents("flipinclude.xhtml");
    }

    /**
     * As {@link #testIncludeAfterConditionalIncludeKeepsItsComponents()}, with a c:catch cutting the first include
     * short.
     */
    @Test
    void testIncludeAfterCaughtIncludeKeepsItsComponents() {
        assertSecondKeepsItsComponents("flipcatch.xhtml");
    }

    /**
     * As {@link #testIncludeAfterConditionalIncludeKeepsItsComponents()}, with a dynamic ui:decorate template deciding
     * whether the first include inserts its row.
     */
    @Test
    void testDecorationAfterDynamicDecorationKeepsItsComponents() {
        assertSecondKeepsItsComponents("flipdecorate.xhtml");
    }

    /**
     * As {@link #testIncludeAfterConditionalIncludeKeepsItsComponents()}, with a tag file whose components are all
     * inside a c:if.
     */
    @Test
    void testTagFileAfterTagFileWithConditionalComponentsKeepsItsComponents() {
        assertSecondKeepsItsComponents("fliptag.xhtml");
    }

    private void assertSecondKeepsItsComponents(String view) {
        open(view);
        assertRows("[1][2]");

        guardAjax(browser.findElement(By.id("form:evenOnly"))::click);
        assertRows("[2]");
        assertCreated("[]");

        guardAjax(browser.findElement(By.id("form:evenOnly"))::click);
        assertRows("[1][2]");
        assertCreated("[1]");
    }

    private void assertCreated(String expected) {
        assertEquals(expected, browser.findElement(By.id("form:created")).getText(), "rows created by the render build");
    }

    private void assertRows(String expected) {
        assertEquals(expected, browser.findElement(By.id("form:rows")).getText());
    }
}

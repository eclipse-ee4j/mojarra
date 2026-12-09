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
package org.eclipse.mojarra.test.issue6209;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.eclipse.mojarra.test.base.BaseIT;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openqa.selenium.By;

/**
 * The query string of an outcome is URL-encoded, and is preserved in the target URL. A redirect parameter of a
 * navigation rule holds a plain value, or an expression. Both arrive at the target view with the same value, whether
 * the target URL comes from h:link, h:button, a redirect, or NavigationCase.getBookmarkableURL().
 *
 * @see <a href="https://github.com/eclipse-ee4j/mojarra/issues/6209">issue 6209</a>
 */
class Issue6209IT extends BaseIT {

    /**
     * The target view receives the plain value of the parameter.
     */
    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
        "outcomeLink                   | [Laurel & Hardy]",
        "outcomeButton                 | [Laurel & Hardy]",
        "outcomeBookmarkableLink       | [Laurel & Hardy]",
        "form:outcomeRedirect          | [Laurel & Hardy]",
        "whitespaceLink                | '[ x ]'",
        "whitespaceButton              | '[ x ]'",
        "whitespaceBookmarkableLink    | '[ x ]'",
        "form:whitespaceRedirect       | '[ x ]'",
        "plusLink                      | [C++ & D]",
        "plusButton                    | [C++ & D]",
        "plusBookmarkableLink          | [C++ & D]",
        "form:plusRedirect             | [C++ & D]",
        "percentLink                   | [50%]",
        "percentButton                 | [50%]",
        "percentBookmarkableLink       | [50%]",
        "form:percentRedirect          | [50%]",
        "expressionLink                | [Laurel & Hardy]",
        "expressionButton              | [Laurel & Hardy]",
        "expressionBookmarkableLink    | [Laurel & Hardy]",
        "form:expressionRedirect       | [Laurel & Hardy]",
    })
    void testTargetViewReceivesValue(String id, String expected) {
        open("start.xhtml");

        guardHttp(browser.findElement(By.id(id))::click);

        assertEquals(expected, browser.findElement(By.id("q")).getText());
    }
}

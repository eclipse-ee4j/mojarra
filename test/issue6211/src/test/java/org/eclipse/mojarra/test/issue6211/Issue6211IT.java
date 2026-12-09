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
package org.eclipse.mojarra.test.issue6211;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.eclipse.mojarra.test.base.BaseIT;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;

/**
 * A navigation case from faces-config.xml is shared by the whole application. The flow parameters of a redirect which
 * leaves a flow through such a navigation case belong to that one redirect, and never end up in the navigation case.
 *
 * @see <a href="https://github.com/eclipse-ee4j/mojarra/issues/6211">issue 6211</a>
 */
class Issue6211IT extends BaseIT {

    @Test
    void testLeavingFlowKeepsNavigationCaseParameters() {
        open("start.xhtml");
        guardHttp(browser.findElement(By.id("form:enterF1"))::click);
        guardHttp(browser.findElement(By.id("form:leave"))::click);
        assertEquals("[1]", browser.findElement(By.id("x")).getText());

        browser.manage().deleteAllCookies();
        open("start.xhtml");

        String href = getHrefURI(browser.findElement(By.id("leaveLink")));
        assertAll(
            () -> assertTrue(href.contains("x=1"), href),
            () -> assertFalse(href.contains("jffi="), href),
            () -> assertFalse(href.contains("jftfdi="), href)
        );
    }
}

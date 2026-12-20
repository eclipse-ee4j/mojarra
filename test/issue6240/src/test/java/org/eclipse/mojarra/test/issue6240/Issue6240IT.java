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
package org.eclipse.mojarra.test.issue6240;

import static java.util.stream.Collectors.toList;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.eclipse.mojarra.test.base.BaseIT;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.ui.Select;

/**
 * Without <code>com.sun.faces.enableStrictSelectItemsVar</code>, the item attributes of an f:selectItems with
 * <code>var</code> are ignored when its value is a Map or holds SelectItem instances. Validation sees the same values as
 * the rendered options, so a postback with them passes.
 *
 * @see <a href="https://github.com/eclipse-ee4j/mojarra/issues/6240">issue 6240</a>
 */
class Issue6240IT extends BaseIT {

    @Test
    void testItemAttributesAreIgnoredForMapAndSelectItems() {
        open("issue6240.xhtml");

        assertEquals(List.of("RED", "GREEN"), textsOf("menuMap"));
        assertEquals(List.of("RED", "GREEN"), textsOf("menuEntry"));
        assertEquals(List.of("Label of RED", "Label of GREEN"), textsOf("menuSelectItems"));

        for (String id : List.of("menuMap", "menuEntry", "menuSelectItems")) {
            new Select(browser.findElement(By.id("form:" + id))).selectByValue("GREEN");
        }
        guardHttp(browser.findElement(By.id("form:submit"))::click);

        assertEquals("", browser.findElement(By.id("form:messages")).getText());
        assertEquals("GREEN GREEN GREEN", browser.findElement(By.id("form:result")).getText());
    }

    private List<String> textsOf(String id) {
        return browser.findElements(By.cssSelector("#form\\:" + id + " option")).stream().map(WebElement::getText).collect(toList());
    }
}

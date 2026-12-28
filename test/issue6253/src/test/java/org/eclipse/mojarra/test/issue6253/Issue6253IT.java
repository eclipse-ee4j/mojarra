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
package org.eclipse.mojarra.test.issue6253;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.eclipse.mojarra.test.base.BaseIT;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;

/**
 * The targets of a composite component are found regardless of the ID which the page author gives to the composite
 * component, also when that ID equals the target or its first ID.
 *
 * @see <a href="https://github.com/eclipse-ee4j/mojarra/issues/6253">issue 6253</a>
 */
class Issue6253IT extends BaseIT {

    private static final String ATTACHED_OBJECTS = "attachedObjects.xhtml";
    private static final String METHOD_EXPRESSIONS = "methodExpressions.xhtml";

    @Test
    void testAttachedObjectInsideNamingContainer() {
        assertValidated(ATTACHED_OBJECTS, "nestedOther", "other:container:input");
        assertValidated(ATTACHED_OBJECTS, "nestedClash", "container:container:input");
    }

    @Test
    void testAttachedObjectInsideNamingContainerTakesPrecedence() {
        assertValidated(ATTACHED_OBJECTS, "precedence", "container:container:input");
    }

    @Test
    void testAttachedObjectTargetStartingWithIdOfCompositeComponent() {
        assertValidated(ATTACHED_OBJECTS, "fullPathClash", "container:container:input");
    }

    @Test
    void testAttachedObjectTargetedByName() {
        assertValidated(ATTACHED_OBJECTS, "byNameClash", "input:input");
    }

    @Test
    void testAttachedObjectIsNotRetargetedToCompositeComponentItself() {
        assertEquals("", submit(ATTACHED_OBJECTS, "absent"));
    }

    @Test
    void testClientBehaviorIsNotRetargetedToNestedCompositeComponentItself() {
        open("nestedClientBehavior.xhtml");
        assertEquals("x", browser.findElement(By.id("form:outer:click:input")).getAttribute("value"));
    }

    @Test
    void testMethodExpressionInsideNamingContainer() {
        assertValidated(METHOD_EXPRESSIONS, "nestedOther", "other:container:input");
        assertValidated(METHOD_EXPRESSIONS, "nestedClash", "container:container:input");
    }

    @Test
    void testMethodExpression() {
        assertValidated(METHOD_EXPRESSIONS, "flatOther", "other:input");
        assertValidated(METHOD_EXPRESSIONS, "flatClash", "input:input");
    }

    @Test
    void testMethodExpressionTargetedByName() {
        assertValidated(METHOD_EXPRESSIONS, "byNameOther", "other:check");
        assertValidated(METHOD_EXPRESSIONS, "byNameClash", "check:check");
    }

    private void assertValidated(String page, String form, String input) {
        assertEquals("validated " + form + ":" + input, submit(page, form));
    }

    private String submit(String page, String form) {
        open(page);
        guardHttp(browser.findElement(By.id(form + ":submit"))::click);
        return browser.findElement(By.id(form + ":messages")).getText();
    }
}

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
package org.eclipse.mojarra.test.issue6205;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.eclipse.mojarra.test.base.BaseIT;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.FindBy;

/**
 * A {@code #{cc}} in the default of a composite attribute, or in an attached object, resolves against the composite which
 * declares it, also when that composite is nested in another composite. The metadata of a composite is cached per
 * application, so each test uses its own pair of composites, and its page is the first to use the inner one.
 *
 * @see <a href="https://github.com/eclipse-ee4j/mojarra/issues/6205">issue 6205</a>
 */
class Issue6205IT extends BaseIT {

    @FindBy(id = "form:outer:inner:label")
    private WebElement label;

    @FindBy(id = "form:outer:inner:ownId")
    private WebElement ownId;

    @FindBy(id = "form:outer:inner:button")
    private WebElement button;

    @FindBy(id = "form:message")
    private WebElement message;

    /**
     * The default resolves a property of the backing component of the declaring composite.
     */
    @Test
    void testDefaultResolvesBackingComponentOfDeclaringComposite() {
        open("issue6205-label.xhtml");
        assertEquals("default label", label.getText());
    }

    /**
     * The default resolves the id of the declaring composite.
     */
    @Test
    void testDefaultResolvesIdOfDeclaringComposite() {
        open("issue6205-ownId.xhtml");
        assertEquals("inner", ownId.getText());
    }

    /**
     * An attached object which the implementation of a composite nests in another composite is retargeted once that other
     * composite is applied. Its {@code #{cc}} still resolves against the composite whose implementation declares it.
     */
    @Test
    void testRetargetedAttachedObjectResolvesDeclaringComposite() {
        open("issue6205-listener.xhtml");
        guardHttp(button::click);
        assertEquals("listener called", message.getText());
    }
}

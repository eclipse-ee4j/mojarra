/*
 * Copyright (c) Contributors to the Eclipse Foundation.
 *
 * This program and the accompanying materials are made available under the
 * terms of the Eclipse Public License v. 2.0 which is available at
 * https://www.eclipse.org/legal/epl-2.0, or the Apache License, Version 2.0
 * which is available at https://www.apache.org/licenses/LICENSE-2.0.
 *
 * This Source Code may also be made available under the following Secondary
 * Licenses when the conditions for such availability set forth in the Eclipse
 * Public License v. 2.0 are satisfied: GPL-2.0 with Classpath-exception-2.0 which
 * is available at https://openjdk.java.net/legal/gplv2+ce.html.
 *
 * SPDX-License-Identifier: EPL-2.0 OR GPL-2.0 WITH Classpath-exception-2.0 or Apache-2.0
 */
package org.eclipse.mojarra.test.clientwindowxss;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URLEncoder;

import org.eclipse.mojarra.test.base.BaseIT;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.support.FindBy;

class ClientWindowXssIT extends BaseIT {

    /** Closes the string literal of the onclick of h:button, sets a marker which survives the navigation, and reopens the literal. */
    private static final String PAYLOAD = "x';localStorage.setItem('xss','executed');'";

    @FindBy(id = "button")
    private WebElement button;

    @FindBy(id = "target")
    private WebElement target;

    /**
     * The client window id is taken from the jfwid request parameter as is. When h:button renders it into the URL of
     * its onclick, it must be URL-encoded so that it cannot break out of the JavaScript string literal.
     */
    @Test
    void testClientWindowIdFromRequestParameterIsEncodedInButtonOnclick() {
        open("button.xhtml?jfwid=" + URLEncoder.encode(PAYLOAD, UTF_8));
        executeScript("localStorage.removeItem('xss')");
        String onclick = button.getAttribute("onclick");

        guardHttp(button::click);
        assertEquals("target", target.getText());
        assertNull(executeScript("return localStorage.getItem('xss')"), "injected script must not run");

        assertFalse(onclick.contains(PAYLOAD), onclick);
        assertTrue(onclick.contains("jfwid=" + URLEncoder.encode(PAYLOAD, UTF_8)), onclick);
    }

    private Object executeScript(String script) {
        return ((JavascriptExecutor) browser).executeScript(script);
    }
}

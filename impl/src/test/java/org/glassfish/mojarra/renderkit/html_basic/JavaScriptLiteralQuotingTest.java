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

package org.glassfish.mojarra.renderkit.html_basic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

import java.util.List;

import org.glassfish.mojarra.renderkit.RenderKitUtils;
import org.junit.jupiter.api.Test;

/**
 * Values which a page author can bind to request data are written into generated JavaScript as one single quoted string literal each, so that a single quote in
 * the value cannot end the literal.
 */
class JavaScriptLiteralQuotingTest extends ScriptRenderingTestBase {

    private static final String VALUE = "x'+alert(1)+'";
    private static final String QUOTED_VALUE = "'x\\'+alert(1)+\\''";
    private static final String ESCAPED_VALUE = "x\\'+alert(1)+\\'";

    @Test
    void commandLinkTargetIsOneStringLiteral() throws Exception {
        String onclick = getCommandLinkOnclick(VALUE);

        assertEquals("mojarra.cljs(document.getElementById('form'),{'form:link':'form:link'}," + QUOTED_VALUE + ");event.preventDefault()", onclick);
    }

    @Test
    void buttonFragmentIsOneStringLiteral() {
        String onclick = new OutcomeTargetButtonRenderer().getOnclick(component, "/page.xhtml#" + VALUE);

        assertEquals("window.location.href='/page.xhtml#" + ESCAPED_VALUE + "'; return false;", onclick);
    }

    @Test
    void eventListenerClientIdAndEventNameAreOneStringLiteralEach() throws Exception {
        when(context.getPartialViewContext().isAjaxRequest()).thenReturn(true);

        RenderKitUtils.addEventListener(context, component, VALUE, "f()");
        RenderKitUtils.flushPendingBehaviorEventListeners(context, component, VALUE);

        assertEquals(List.of("mojarra.ael(" + QUOTED_VALUE + "," + QUOTED_VALUE + ",['f()'])"), evalScripts);
    }

    @Test
    void ajaxSourceEventAndIdsAreOneStringLiteralEach() {
        String script = getAjaxScript(VALUE, VALUE, List.of(VALUE, "@form"), List.of("@this", VALUE));

        assertEquals("mojarra.ab(" + QUOTED_VALUE + ",event," + QUOTED_VALUE + ",'" + ESCAPED_VALUE + " @form','@this " + ESCAPED_VALUE + "')", script);
    }

    @Test
    void websocketUrlClientIdAndEventAreOneStringLiteralEach() throws Exception {
        String initScript = getWebsocketInitScript(VALUE, "channel", "ws://" + VALUE + "/ctx", VALUE);
        List<String> closeAndOpenScripts = getWebsocketCloseAndOpenScripts(VALUE);

        assertEquals(
            "faces.push.init(" + QUOTED_VALUE + ",'ws://" + ESCAPED_VALUE + "/ctx','channel',null,null,null,null,{" + QUOTED_VALUE
                + ":[function(event){f()}]},true);",
            initScript
        );
        assertEquals(List.of("faces.push.close(" + QUOTED_VALUE + ");", "faces.push.open(" + QUOTED_VALUE + ");"), closeAndOpenScripts);
    }

    @Test
    void debugHotkeyIsOneStringLiteral() throws Exception {
        String script = getDebugScript(VALUE, "/page.xhtml");

        assertTrue(script.contains("String.fromCharCode(e.keyCode) == " + QUOTED_VALUE.toUpperCase() + " "), script);
    }

}

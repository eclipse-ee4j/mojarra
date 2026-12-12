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
 * Values which are written into generated JavaScript appear there as one single quoted string literal each.
 */
class GeneratedScriptLiteralTest extends ScriptRenderingTestBase {

    @Test
    void commandLinkSubmitHasOneStringLiteralPerArgument() throws Exception {
        String onclick = getCommandLinkOnclick("_blank");

        assertEquals("mojarra.cljs(document.getElementById('form'),{'form:link':'form:link'},'_blank');event.preventDefault()", onclick);
    }

    @Test
    void commandLinkOutsideFormHasEmptyFormIdLiteral() throws Exception {
        when(component.getParent()).thenReturn(null);

        String onclick = getCommandLinkOnclick(null);

        assertEquals("mojarra.cljs(document.getElementById(''),{'form:link':'form:link'},'');event.preventDefault()", onclick);
    }

    @Test
    void buttonTargetUrlIsOneStringLiteral() {
        String onclick = new OutcomeTargetButtonRenderer().getOnclick(component, "/page.xhtml?a=1&b=2#top");

        assertEquals("window.location.href='/page.xhtml?a=1\\u0026b=2#top'; return false;", onclick);
    }

    @Test
    void eventListenerHasOneStringLiteralPerArgument() throws Exception {
        when(context.getPartialViewContext().isAjaxRequest()).thenReturn(true);

        RenderKitUtils.addEventListener(context, component, "click", "f()");
        RenderKitUtils.flushPendingBehaviorEventListeners(context, component, null);

        assertEquals(List.of("mojarra.ael('form:link','click',['f()'])"), evalScripts);
    }

    @Test
    void ajaxCommandHasOneStringLiteralPerArgument() {
        String script = getAjaxScript("form:link", "click", List.of("@form", "form:input"), List.of("@this", "form:output"));

        assertEquals("mojarra.ab('form:link',event,'click','@form form:input','@this form:output')", script);
    }

    @Test
    void websocketScriptsHaveOneStringLiteralPerArgument() throws Exception {
        String initScript = getWebsocketInitScript("form:ws", "channel", "ws://host/ctx/jakarta.faces.push/channel?a=1&b=2", "event");
        List<String> closeAndOpenScripts = getWebsocketCloseAndOpenScripts("form:ws");

        assertEquals(
            "faces.push.init('form:ws','ws://host/ctx/jakarta.faces.push/channel?a=1\\u0026b=2','channel',null,null,null,null,{'event':[function(event){f()}]},true);",
            initScript
        );
        assertEquals(List.of("faces.push.close('form:ws');", "faces.push.open('form:ws');"), closeAndOpenScripts);
    }

    @Test
    void debugWindowUrlIsOneStringLiteral() throws Exception {
        String script = getDebugScript("d", "/page.xhtml?a=1");

        assertTrue(script.contains("String.fromCharCode(e.keyCode) == 'D' "), script);
        assertTrue(script.contains("faceletsDebugWindow('/page.xhtml?a=1\\u0026facelets.ui.DebugOutput="), script);
    }

}

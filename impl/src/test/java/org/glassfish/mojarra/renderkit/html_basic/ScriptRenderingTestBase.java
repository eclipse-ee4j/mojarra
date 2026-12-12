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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import jakarta.faces.application.Application;
import jakarta.faces.application.ProjectStage;
import jakarta.faces.application.ResourceHandler;
import jakarta.faces.application.ViewHandler;
import jakarta.faces.component.TransientStateHelper;
import jakarta.faces.component.UIComponent;
import jakarta.faces.component.UIForm;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.component.UIWebsocket;
import jakarta.faces.component.behavior.AjaxBehavior;
import jakarta.faces.component.behavior.ClientBehavior;
import jakarta.faces.component.behavior.ClientBehaviorContext;
import jakarta.faces.component.search.SearchExpressionContext;
import jakarta.faces.component.search.SearchExpressionHandler;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.context.PartialViewContext;
import jakarta.faces.context.ResponseWriter;
import jakarta.faces.event.PreRenderViewEvent;

import org.glassfish.mojarra.cdi.CdiUtils;
import org.glassfish.mojarra.facelets.tag.ui.UIDebug;
import org.glassfish.mojarra.facelets.util.DevTools;
import org.glassfish.mojarra.push.WebsocketChannelManager;
import org.glassfish.mojarra.push.WebsocketFacesListener;
import org.glassfish.mojarra.renderkit.RenderKitUtils;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

/**
 * A mocked {@link FacesContext} for rendering generated scripts of a component <code>form:link</code> in a form <code>form</code>, in a view
 * <code>/page.xhtml</code>.
 */
abstract class ScriptRenderingTestBase {

    private static final String NO_HANDLER = "null";

    protected FacesContext context;
    protected Application application;
    protected UIComponent component;
    protected final List<String> evalScripts = new ArrayList<>();

    private final Map<Object, Object> transientState = new HashMap<>();

    @BeforeEach
    void setUpContext() {
        context = mock(FacesContext.class);
        application = mock(Application.class);
        ExternalContext externalContext = mock(ExternalContext.class);
        PartialViewContext partialViewContext = mock(PartialViewContext.class);
        when(context.getApplication()).thenReturn(application);
        when(context.getExternalContext()).thenReturn(externalContext);
        when(externalContext.getSessionMap()).thenReturn(new HashMap<>());
        when(context.getAttributes()).thenReturn(new HashMap<>());
        when(context.getPartialViewContext()).thenReturn(partialViewContext);
        when(partialViewContext.getEvalScripts()).thenReturn(evalScripts);

        UIForm form = mock(UIForm.class);
        when(form.getClientId(context)).thenReturn("form");
        component = mock(UIComponent.class);
        when(component.getAttributes()).thenReturn(new HashMap<>());
        when(component.getParent()).thenReturn(form);
        when(component.getClientId(context)).thenReturn("form:link");
        when(component.getClientId()).thenReturn("form:link");
        TransientStateHelper transientStateHelper = mock(TransientStateHelper.class);
        when(transientStateHelper.getTransient(any())).thenAnswer(call -> transientState.get(call.getArgument(0)));
        when(transientStateHelper.putTransient(any(), any())).thenAnswer(call -> transientState.put(call.getArgument(0), call.getArgument(1)));
        when(component.getTransientStateHelper()).thenReturn(transientStateHelper);
        when(application.getResourceHandler()).thenReturn(mock(ResourceHandler.class));
    }

    /**
     * Returns the <code>click</code> listener which a command link with the given target registers.
     */
    @SuppressWarnings("unchecked")
    protected String getCommandLinkOnclick(String target) throws IOException {
        RenderKitUtils.renderOnclickEventListener(context, component, null, target, true);

        Map<String, List<String>> pendingListeners = (Map<String, List<String>>) transientState.values().iterator().next();
        return pendingListeners.get("click").get(0);
    }

    /**
     * Returns the <code>faces.push.init</code> script of a connected websocket with the given client id, channel and URL, and one client behavior
     * <code>f()</code> on the given event.
     */
    protected String getWebsocketInitScript(String clientId, String channel, String url, String event) throws IOException {
        UIWebsocket websocket = mockWebsocket(clientId, channel);
        ClientBehavior behavior = mock(ClientBehavior.class);
        when(behavior.getScript(any())).thenReturn("f()");
        when(websocket.getClientBehaviors()).thenReturn(Map.of(event, List.of(behavior)));
        WebsocketChannelManager channelManager = mock(WebsocketChannelManager.class);
        when(channelManager.register(any(), any(), any(), any())).thenReturn(url);
        ResourceHandler resourceHandler = mock(ResourceHandler.class);
        when(resourceHandler.isResourceRendered(any(), any(), any())).thenReturn(true);
        when(application.getResourceHandler()).thenReturn(resourceHandler);
        ResponseWriter writer = mock(ResponseWriter.class);
        when(context.getResponseWriter()).thenReturn(writer);

        try (MockedStatic<CdiUtils> cdiUtils = mockStatic(CdiUtils.class)) {
            cdiUtils.when(() -> CdiUtils.getBeanReference(WebsocketChannelManager.class)).thenReturn(channelManager);
            new WebsocketRenderer().encodeEnd(context, websocket);
        }

        ArgumentCaptor<Object> script = ArgumentCaptor.forClass(Object.class);
        verify(writer).writeText(script.capture(), isNull(), isNull());
        return script.getValue().toString();
    }

    /**
     * Returns the <code>faces.push.close</code> and <code>faces.push.open</code> scripts which an ajax request renders when a websocket with the given client
     * id is disconnected and connected again.
     */
    protected List<String> getWebsocketCloseAndOpenScripts(String clientId) {
        UIWebsocket websocket = mockWebsocket(clientId, "channel");
        when(context.getPartialViewContext().isAjaxRequest()).thenReturn(true);
        WebsocketFacesListener.isNew(context, websocket);

        when(websocket.isConnected()).thenReturn(false);
        new WebsocketFacesListener().processEvent(new PreRenderViewEvent(context, context.getViewRoot()));
        when(websocket.isConnected()).thenReturn(true);
        new WebsocketFacesListener().processEvent(new PreRenderViewEvent(context, context.getViewRoot()));

        return evalScripts;
    }

    private UIWebsocket mockWebsocket(String clientId, String channel) {
        UIViewRoot viewRoot = mock(UIViewRoot.class);
        when(viewRoot.getViewMap()).thenReturn(new HashMap<>());
        when(context.getViewRoot()).thenReturn(viewRoot);
        UIWebsocket websocket = mock(UIWebsocket.class);
        when(websocket.getClientId(context)).thenReturn(clientId);
        when(websocket.getChannel()).thenReturn(channel);
        when(websocket.getOnopen()).thenReturn(NO_HANDLER);
        when(websocket.getOnmessage()).thenReturn(NO_HANDLER);
        when(websocket.getOnerror()).thenReturn(NO_HANDLER);
        when(websocket.getOnclose()).thenReturn(NO_HANDLER);
        when(websocket.isConnected()).thenReturn(true);
        when(websocket.isRendered()).thenReturn(true);
        when(websocket.getAttributes()).thenReturn(new HashMap<>());
        when(viewRoot.findComponent(clientId)).thenReturn(websocket);
        return websocket;
    }

    /**
     * Returns the <code>mojarra.ab</code> script of an ajax behavior with the given source id, event name and ids, where every id which is not a keyword
     * resolves to itself.
     */
    @SuppressWarnings("try")
    protected String getAjaxScript(String sourceId, String eventName, List<String> execute, List<String> render) {
        SearchExpressionHandler searchExpressionHandler = mock(SearchExpressionHandler.class);
        when(searchExpressionHandler.resolveClientId(any(), any())).thenAnswer(invocation -> invocation.getArgument(1));
        when(application.getSearchExpressionHandler()).thenReturn(searchExpressionHandler);
        AjaxBehavior behavior = new AjaxBehavior();
        behavior.setExecute(execute);
        behavior.setRender(render);
        ClientBehaviorContext behaviorContext = ClientBehaviorContext.createClientBehaviorContext(context, component, eventName, sourceId, null);

        try (MockedStatic<SearchExpressionContext> searchExpressionContext = mockStatic(SearchExpressionContext.class)) {
            return new AjaxBehaviorRenderer().getScript(behaviorContext, behavior);
        }
    }

    /**
     * Returns the script which <code>ui:debug</code> renders with the given hotkey in a view with the given action URL.
     */
    @SuppressWarnings("try")
    protected String getDebugScript(String hotkey, String actionURL) throws IOException {
        ViewHandler viewHandler = mock(ViewHandler.class);
        when(application.getViewHandler()).thenReturn(viewHandler);
        UIViewRoot viewRoot = new UIViewRoot();
        viewRoot.setViewId("/page.xhtml");
        when(context.getViewRoot()).thenReturn(viewRoot);
        when(viewHandler.getActionURL(context, "/page.xhtml")).thenReturn(actionURL);
        ResponseWriter writer = mock(ResponseWriter.class);
        when(context.getResponseWriter()).thenReturn(writer);
        when(context.isProjectStage(ProjectStage.Development)).thenReturn(true);
        UIDebug debug = new UIDebug();
        debug.setHotkey(hotkey);

        try (MockedStatic<DevTools> devTools = mockStatic(DevTools.class)) {
            debug.encodeBegin(context);
        }

        ArgumentCaptor<Object> script = ArgumentCaptor.forClass(Object.class);
        verify(writer).writeText(script.capture(), isNull(), isNull());
        return script.getValue().toString();
    }

}

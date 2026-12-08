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

package org.glassfish.mojarra.application.view;

import static java.util.Collections.emptyList;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

import java.lang.reflect.Field;
import java.net.URL;
import java.util.List;

import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.view.ViewDeclarationLanguageFactory;

import org.glassfish.mojarra.application.resource.FaceletWebappResourceHelper;
import org.glassfish.mojarra.application.resource.ResourceHelper;
import org.glassfish.mojarra.util.Util;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/**
 * A flow definition file (<code>&lt;flow-id&gt;-flow.xml</code>) is application configuration, parsed as XML when the application starts. It is never a view:
 * building it as a Facelet would evaluate its EL expressions, such as the flow initializer and finalizer, on any request for it, and would serve flow
 * definitions which live only in <code>META-INF/flows</code> of a JAR.
 */
class FlowDefinitionFileIsNoViewTest {

    private static final String FLOW_DEFINITION = "/flowb/flowb-flow.xml";

    @Test
    void flowDefinitionIsNoViewWithDefaultSuffixes() throws Exception {
        FaceletViewHandlingStrategy strategy = strategy(new String[] { ".xhtml", ".view.xml" }, null);

        try (MockedStatic<Util> util = mockStatic(Util.class, CALLS_REAL_METHODS)) {
            util.when(() -> Util.isViewIdExactMappedToFacesServlet(anyString())).thenReturn(false);

            assertFalse(strategy.handlesViewId(FLOW_DEFINITION));
            assertTrue(strategy.handlesViewId("/flowb/flowb.xhtml"));
        }
    }

    @Test
    void flowDefinitionInWebappIsNoFaceletResource() throws Exception {
        FacesContext context = context(emptyList());
        when(context.getExternalContext().getResource(anyString())).thenReturn(new URL("file:/app" + FLOW_DEFINITION));

        assertNull(helper().findResource(null, FLOW_DEFINITION, null, false, context));
        assertNull(helper().findResource(null, "/flowb/flowb-FLOW.XML", null, false, context));
        assertNotNull(helper().findResource(null, "/flowb/flowb.xhtml", null, false, context));
    }

    @Test
    void flowDefinitionInContractIsNoFaceletResource() throws Exception {
        FacesContext context = context(List.of("contract"));
        when(context.getExternalContext().getResource(anyString())).thenReturn(new URL("file:/app/contracts/contract" + FLOW_DEFINITION));
        FaceletWebappResourceHelper helper = helper();
        ResourceHelper webappResourceHelper = mock(ResourceHelper.class);
        when(webappResourceHelper.getBaseContractsPath()).thenReturn("/contracts");
        setField(FaceletWebappResourceHelper.class, helper, "webappResourceHelper", webappResourceHelper);

        assertNull(helper.findResource(null, FLOW_DEFINITION, null, false, context));
        assertEquals("contract", helper.findResource(null, "/flowb/flowb.xhtml", null, false, context).getContract());
    }

    @Test
    void flowDefinitionInJarIsNoFaceletResource() throws Exception {
        FacesContext context = context(emptyList());

        assertNull(helper().findResource(null, "/jarflow/jarflow-flow.xml", null, false, context));
        assertNotNull(helper().findResource(null, "/jarflow/jarflow.xhtml", null, false, context));
    }

    /**
     * A view whose name ends in <code>-flow</code> is an ordinary view. With several Facelets suffixes, the lookup moves on to the next suffix when the
     * candidate with the <code>.xml</code> suffix does not exist.
     */
    @Test
    void viewNamedLikeAFlowDefinitionResolvesToNextSuffix() throws Exception {
        FaceletViewHandlingStrategy strategy = strategy(new String[] { ".xml", ".xhtml" }, null);
        doAnswer(invocation -> ((String) invocation.getArgument(1)).endsWith(".xhtml")).when(strategy).viewExists(any(), anyString());
        ViewHandlingStrategyManager manager = mock(ViewHandlingStrategyManager.class, withSettings().defaultAnswer(CALLS_REAL_METHODS));
        manager.setViewHandlingStrategies(new ViewHandlingStrategy[] { strategy });
        ViewDeclarationLanguageFactory factory = mock(ViewDeclarationLanguageFactory.class);
        when(factory.getViewDeclarationLanguage(anyString())).thenAnswer(invocation -> manager.getStrategy(invocation.getArgument(0)));
        MultiViewHandler handler = mock(MultiViewHandler.class, withSettings().defaultAnswer(CALLS_REAL_METHODS));
        setField(MultiViewHandler.class, handler, "configuredExtensions", List.of(".xml", ".xhtml"));
        setField(MultiViewHandler.class, handler, "vdlFactory", factory);

        assertEquals("/checkout/order-flow.xhtml", handler.convertViewId(mock(FacesContext.class), "/checkout/order-flow.jsf"));
    }

    private static FaceletViewHandlingStrategy strategy(String[] faceletResourceSuffixes, String[] prefixes) throws Exception {
        FaceletViewHandlingStrategy strategy = mock(FaceletViewHandlingStrategy.class, withSettings().defaultAnswer(CALLS_REAL_METHODS));
        setField(FaceletViewHandlingStrategy.class, strategy, "faceletResourceSuffixes", faceletResourceSuffixes);
        setField(FaceletViewHandlingStrategy.class, strategy, "prefixesArray", prefixes);
        return strategy;
    }

    private static FaceletWebappResourceHelper helper() {
        return mock(FaceletWebappResourceHelper.class, withSettings().defaultAnswer(CALLS_REAL_METHODS));
    }

    private static FacesContext context(List<String> contracts) {
        FacesContext context = mock(FacesContext.class);
        when(context.getResourceLibraryContracts()).thenReturn(contracts);
        when(context.getExternalContext()).thenReturn(mock(ExternalContext.class));
        return context;
    }

    private static void setField(Class<?> type, Object target, String name, Object value) throws Exception {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

}

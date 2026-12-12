/*
 * Copyright (c) 2026 Contributors to Eclipse Foundation.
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

package com.sun.faces.application.view;

import static com.sun.faces.config.WebConfiguration.WebContextInitParameter.FaceletsSuffix;
import static jakarta.servlet.http.MappingMatch.EXACT;
import static jakarta.servlet.http.MappingMatch.EXTENSION;
import static jakarta.servlet.http.MappingMatch.PATH;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.sun.faces.config.WebConfiguration;
import com.sun.faces.junit.JUnitFacesTestCaseBase;
import com.sun.faces.mock.MockFacesMappingSupport;

import jakarta.faces.FactoryFinder;
import jakarta.faces.application.Application;
import jakarta.faces.application.ViewHandler;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.render.RenderKit;
import jakarta.faces.render.RenderKitFactory;
import jakarta.faces.render.ResponseStateManager;

public class MultiViewHandlerTest extends JUnitFacesTestCaseBase {

    private static final String CONTEXT_PATH = "/app";

    private MultiViewHandler viewHandler;

    @Override
    @BeforeEach
    public void setUp() throws Exception {
        super.setUp();
        FactoryFinder.setFactory(FactoryFinder.VIEW_DECLARATION_LANGUAGE_FACTORY, ViewDeclarationLanguageFactoryImpl.class.getName());
        viewHandler = new MultiViewHandler();
    }

    @Test
    public void getActionURLReturnsExactHitForConfiguredFaceletsExtension() {
        configureRequest(MockFacesMappingSupport.mapping(EXACT, "/exact", "exact"), "/exact", "/target", "*.xhtml", "/faces/*");

        assertEquals("/app/target", viewHandler.getActionURL(facesContext, "/target.xhtml"));
    }

    @Test
    public void getActionURLKeepsExtensionFallbackForExactRequests() {
        configureRequest(MockFacesMappingSupport.mapping(EXACT, "/exact", "exact"), "/exact", "*.xhtml");
        String exactRequestUrl = viewHandler.getActionURL(facesContext, "/fallback.xhtml");

        configureRequest(MockFacesMappingSupport.mapping(EXTENSION, "*.xhtml", "fallback"), "/exact", "*.xhtml");
        String extensionBaselineUrl = viewHandler.getActionURL(facesContext, "/fallback.xhtml");

        assertEquals("/app/fallback.xhtml", exactRequestUrl);
        assertEquals(extensionBaselineUrl, exactRequestUrl);
    }

    @Test
    public void getActionURLKeepsDirectPathBehavior() {
        configureRequest(MockFacesMappingSupport.mapping(PATH, "/faces/*", "fallback"), "/exact", "/faces/*");

        assertEquals("/app/faces/fallback.xhtml", viewHandler.getActionURL(facesContext, "/fallback.xhtml"));
    }

    @Test
    public void getActionURLPrefersExtensionFallbackWhenBothWildcardsExist() {
        configureRequest(MockFacesMappingSupport.mapping(EXACT, "/exact", "exact"), "/exact", "*.jsf", "/faces/*");

        String exactRequestUrl = viewHandler.getActionURL(facesContext, "/fallback.xhtml");

        assertEquals("/app/fallback.jsf", exactRequestUrl);
    }

    @Test
    public void getActionURLThrowsWhenNoWildcardFallbackExists() {
        configureRequest(MockFacesMappingSupport.mapping(EXACT, "/exact", "exact"), "/exact");

        assertThrows(IllegalStateException.class, () -> viewHandler.getActionURL(facesContext, "/fallback.xhtml"));
    }

    @Test
    public void calculateRenderKitIdIgnoresAnUnknownRenderKitIdParameter() {
        facesContext.setViewRoot(new UIViewRoot());
        externalContext.getRequestParameterMap().put(ResponseStateManager.RENDER_KIT_ID_PARAM, "unknown\nline");

        assertEquals(RenderKitFactory.HTML_BASIC_RENDER_KIT, viewHandler.calculateRenderKitId(facesContext));
    }

    @Test
    public void calculateRenderKitIdTakesAKnownRenderKitIdParameter() {
        facesContext.setViewRoot(new UIViewRoot());
        RenderKitFactory renderKitFactory = (RenderKitFactory) FactoryFinder.getFactory(FactoryFinder.RENDER_KIT_FACTORY);
        renderKitFactory.addRenderKit("custom", mock(RenderKit.class));
        externalContext.getRequestParameterMap().put(ResponseStateManager.RENDER_KIT_ID_PARAM, "custom");

        assertEquals("custom", viewHandler.calculateRenderKitId(facesContext));
    }

    private void configureRequest(jakarta.servlet.http.HttpServletMapping mapping, String... servletMappings) {
        request = MockFacesMappingSupport.request(CONTEXT_PATH, mapping, session);
        externalContext = MockFacesMappingSupport.externalContext(servletContext, request, response);
        facesContext.setExternalContext(externalContext);
        MockFacesMappingSupport.setFacesServletMappings(servletContext, servletMappings);
    }

    // --- getRedirectURL ---

    /**
     * The parameters hold plain values, such as the redirect parameters of a navigation rule, which the external context
     * encodes into the redirect URL.
     */
    @Test
    @SuppressWarnings("unchecked")
    public void getRedirectURLPassesParameterValuesAsTheyAre() {
        FacesContext context = mock(FacesContext.class);
        ExternalContext external = mock(ExternalContext.class);
        Application application = mock(Application.class);
        ViewHandler applicationViewHandler = mock(ViewHandler.class);
        when(context.getExternalContext()).thenReturn(external);
        when(context.getApplication()).thenReturn(application);
        when(application.getViewHandler()).thenReturn(applicationViewHandler);
        when(applicationViewHandler.getActionURL(context, "/page.xhtml")).thenReturn("/app/page.xhtml");
        ArgumentCaptor<Map<String, List<String>>> parameters = ArgumentCaptor.forClass(Map.class);
        when(external.encodeRedirectURL(eq("/app/page.xhtml"), parameters.capture())).thenReturn("/app/page.xhtml");

        viewHandler.getRedirectURL(context, "/page.xhtml", Map.of("q", List.of("C++", "50%")), false);

        assertEquals(Map.of("q", List.of("C++", "50%")), parameters.getValue());
    }

    // --- convertViewId ---

    /**
     * Builds a view handler whose configured Facelets suffixes are the given ones. The suffixes are read once, when
     * the view handler is constructed, so the parameter has to be in place before that.
     */
    private MultiViewHandler viewHandlerWithFaceletsSuffixes(String faceletsSuffixes) {
        WebConfiguration.getInstance(servletContext).overrideContextInitParameter(FaceletsSuffix, faceletsSuffixes);

        return new MultiViewHandler();
    }

    @Test
    public void convertViewIdReplacesAnyExtensionWithTheConfiguredOne() {
        MultiViewHandler handler = viewHandlerWithFaceletsSuffixes(".xhtml");

        assertEquals("/foo.xhtml", handler.convertViewId(facesContext, "/foo.jsf"));
        assertEquals("/foo.xhtml", handler.convertViewId(facesContext, "/foo.xhtml"));
    }

    @Test
    public void convertViewIdAppendsWhenTheViewIdCarriesNoExtension() {
        MultiViewHandler handler = viewHandlerWithFaceletsSuffixes(".xhtml");

        assertEquals("/foo.xhtml", handler.convertViewId(facesContext, "/foo"));
    }

    /**
     * Only the last dot separates the extension, so a dot in a directory segment must be left alone.
     */
    @Test
    public void convertViewIdIgnoresADotInADirectorySegment() {
        MultiViewHandler handler = viewHandlerWithFaceletsSuffixes(".xhtml");

        assertEquals("/a.b/foo.xhtml", handler.convertViewId(facesContext, "/a.b/foo.jsf"));
        assertEquals("/a.b/foo.xhtml", handler.convertViewId(facesContext, "/a.b/foo"));
    }

    /**
     * A single configured suffix admits no alternative, so the candidate is returned without consulting the physical
     * resource, which keeps the common case free of that lookup.
     *
     * @see https://github.com/eclipse-ee4j/mojarra/issues/5918
     */
    @Test
    public void convertViewIdReturnsTheOnlyCandidateWhenOneSuffixIsConfigured() {
        MultiViewHandler handler = viewHandlerWithFaceletsSuffixes(".page");

        assertEquals("/foo.page", handler.convertViewId(facesContext, "/foo.jsf"));
    }

}

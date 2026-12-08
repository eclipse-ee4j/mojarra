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

package org.glassfish.mojarra.application.resource;

import static org.glassfish.mojarra.config.MojarraContextParam.COMPRESSABLE_MIME_TYPES;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import jakarta.faces.application.Application;
import jakarta.faces.application.ProjectStage;
import jakarta.faces.application.ResourceHandler;
import jakarta.faces.application.ViewHandler;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;

import org.glassfish.mojarra.application.ApplicationAssociate;
import org.glassfish.mojarra.mock.MockServletContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

/**
 * Request parameters of a resource request cannot grow the resource cache. The <code>con</code> parameter selects a resource library contract only when the
 * application has that contract; any other value is treated as absent. The <code>loc</code> parameter is accepted only when it holds a locale prefix of the
 * message bundle for the default or a supported locale, or one which was read from the message bundle before. A resource found without the requested locale
 * prefix carries no locale prefix and is cached under the requested one.
 */
class ResourceManagerRequestParamTest {

    private static final String CONTRACT = "requestParamTestContract";
    private static final String UNAVAILABLE_CONTRACT = "requestParamTestUnavailable";
    private static final String LIBRARY = "requestParamTestLibrary";
    private static final String NAME = "request-param-test.js";
    private static final String NAME_WITHOUT_LIBRARY = "request-param-test-nolib.js";
    private static final String NAME_WITHOUT_LIBRARY_NOT_LOCALIZED = "request-param-test-nolib-plain.js";
    private static final String CONTENT_TYPE = "text/javascript";
    private static final int DISTINCT_VALUES = 100;

    private static final String MESSAGE_BUNDLE = "requestParamTestMessages";
    private static final String BUNDLE_LOCALE_PREFIX = "fr";
    private static final int ALIASES = 20;

    private final Map<String, String> requestParameters = new HashMap<>();
    private Locale defaultLocale;
    private FacesContext context;
    private Application application;
    private ExternalContext externalContext;
    private ViewHandler viewHandler;
    private ResourceCache cache;
    private ResourceManager manager;

    @BeforeEach
    void setUp() {
        defaultLocale = Locale.getDefault();
        Locale.setDefault(Locale.ROOT);
        context = mock(FacesContext.class);
        externalContext = mock(ExternalContext.class);
        application = mock(Application.class);
        viewHandler = mock(ViewHandler.class);
        when(application.getViewHandler()).thenReturn(viewHandler);
        when(viewHandler.calculateLocale(context)).thenReturn(Locale.ENGLISH);
        when(application.getSupportedLocales()).thenReturn(Collections.emptyIterator());
        ResourceHandler resourceHandler = mock(ResourceHandler.class);
        when(context.getExternalContext()).thenReturn(externalContext);
        when(context.getApplication()).thenReturn(application);
        when(application.getResourceHandler()).thenReturn(resourceHandler);
        when(application.getProjectStage()).thenReturn(ProjectStage.Production);
        when(resourceHandler.isResourceRequest(context)).thenReturn(true);
        when(externalContext.getApplicationMap()).thenReturn(new HashMap<>());
        when(externalContext.getContext()).thenReturn(new MockServletContext());
        when(externalContext.getRequestParameterMap()).thenReturn(requestParameters);
        FakeFacesContext.setCurrent(context);

        ApplicationAssociate associate = mock(ApplicationAssociate.class);
        when(associate.isAvailableResourceLibraryContract(CONTRACT)).thenReturn(true);
        ApplicationAssociate.setCurrentInstance(associate);

        cache = spy(new ResourceCache(-1L));
        manager = new ResourceManager(cache);
    }

    @AfterEach
    void tearDown() {
        Locale.setDefault(defaultLocale);
        ApplicationAssociate.setCurrentInstance(null);
        FakeFacesContext.setCurrent(null);
    }

    @Test
    void unknownContractsShareOneCacheEntryWithoutContract() {
        for (int i = 0; i < DISTINCT_VALUES; i++) {
            requestParameters.put("con", "unknown" + i);
            ResourceInfo info = manager.findResource(LIBRARY, NAME, CONTENT_TYPE, context);
            assertNotNull(info);
            assertNull(info.getContract());
        }

        assertEquals(1, cacheKeys().size());
    }

    @Test
    void availableContractSelectsResourceOfContract() {
        requestParameters.put("con", CONTRACT);

        assertEquals(CONTRACT, manager.findResource(LIBRARY, NAME, CONTENT_TYPE, context).getContract());
    }

    @Test
    void unknownContractsWithoutLibraryShareOneCacheEntryWithoutContract() {
        for (int i = 0; i < DISTINCT_VALUES; i++) {
            requestParameters.put("con", "unknown" + i);
            ResourceInfo info = manager.findResource(null, NAME_WITHOUT_LIBRARY, CONTENT_TYPE, context);
            assertNotNull(info);
            assertNull(info.getContract());
        }

        assertEquals(1, cacheKeys().size());
    }

    @Test
    void availableContractWithoutLibrarySelectsResourceOfContract() {
        requestParameters.put("con", CONTRACT);

        assertEquals(CONTRACT, manager.findResource(null, NAME_WITHOUT_LIBRARY, CONTENT_TYPE, context).getContract());
    }

    @Test
    void existingButUnavailableContractWithoutLibraryIsIgnored() {
        requestParameters.put("con", UNAVAILABLE_CONTRACT);

        assertNull(manager.findResource(null, NAME_WITHOUT_LIBRARY, CONTENT_TYPE, context).getContract());
        assertEquals(1, cacheKeys().size());
    }

    @ParameterizedTest
    @ValueSource(strings = { "", " ", "..", "../" + CONTRACT, CONTRACT + "/", CONTRACT + "/..", "x/../" + CONTRACT })
    void unavailableContractSelectsResourceWithoutContract(String contract) {
        requestParameters.put("con", contract);

        assertNull(manager.findResource(LIBRARY, NAME, CONTENT_TYPE, context).getContract());
    }

    @Test
    void localePrefixAliasingDirectoryIsIgnored() {
        for (int i = 1; i <= ALIASES; i++) {
            requestParameters.put("loc", BUNDLE_LOCALE_PREFIX + "/.".repeat(i));
            assertNotNull(manager.findResource(null, NAME_WITHOUT_LIBRARY, CONTENT_TYPE, context));
        }

        assertEquals(1, cacheKeys().size());
    }

    @Test
    void localePrefixFromBundleIsAcceptedFromRequest() {
        when(application.getMessageBundle()).thenReturn(MESSAGE_BUNDLE);
        when(viewHandler.calculateLocale(context)).thenReturn(Locale.FRENCH);
        assertEquals(BUNDLE_LOCALE_PREFIX, manager.findResource(LIBRARY, NAME, CONTENT_TYPE, context).getLocalePrefix());

        when(viewHandler.calculateLocale(context)).thenReturn(Locale.ENGLISH);
        requestParameters.put("loc", BUNDLE_LOCALE_PREFIX);

        assertEquals(BUNDLE_LOCALE_PREFIX, manager.findResource(LIBRARY, NAME, CONTENT_TYPE, context).getLocalePrefix());
    }

    @Test
    void localePrefixOfSupportedLocaleIsAcceptedFromRequestBeforeAnyRender() {
        when(application.getMessageBundle()).thenReturn(MESSAGE_BUNDLE);
        when(application.getSupportedLocales()).thenReturn(List.of(Locale.FRENCH).iterator());
        requestParameters.put("loc", BUNDLE_LOCALE_PREFIX);

        assertEquals(BUNDLE_LOCALE_PREFIX, manager.findResource(LIBRARY, NAME, CONTENT_TYPE, context).getLocalePrefix());
    }

    @Test
    void resourceWithoutLocalizedVariantIsCachedUnderRequestedLocalePrefix() {
        when(application.getMessageBundle()).thenReturn(MESSAGE_BUNDLE);
        when(application.getDefaultLocale()).thenReturn(Locale.FRENCH);
        requestParameters.put("loc", BUNDLE_LOCALE_PREFIX);

        manager.findResource(null, NAME_WITHOUT_LIBRARY_NOT_LOCALIZED, CONTENT_TYPE, context);
        manager.findResource(null, NAME_WITHOUT_LIBRARY_NOT_LOCALIZED, CONTENT_TYPE, context);

        verify(cache, times(1)).add(any(), any(), any());
        assertNotNull(cache.get(NAME_WITHOUT_LIBRARY_NOT_LOCALIZED, null, BUNDLE_LOCALE_PREFIX, List.of()));
    }

    @Test
    void compressedResourceWithoutLocalizedVariantIsCachedUnderRequestedLocalePrefix() {
        MockServletContext compressingServletContext = new MockServletContext();
        compressingServletContext.addInitParameter(COMPRESSABLE_MIME_TYPES.getName(), CONTENT_TYPE);
        when(externalContext.getContext()).thenReturn(compressingServletContext);
        manager = new ResourceManager(cache);
        when(application.getMessageBundle()).thenReturn(MESSAGE_BUNDLE);
        when(application.getDefaultLocale()).thenReturn(Locale.FRENCH);
        requestParameters.put("loc", BUNDLE_LOCALE_PREFIX);

        manager.findResource(null, NAME_WITHOUT_LIBRARY_NOT_LOCALIZED, CONTENT_TYPE, context);
        manager.findResource(null, NAME_WITHOUT_LIBRARY_NOT_LOCALIZED, CONTENT_TYPE, context);

        verify(cache, times(1)).add(any(), any(), any());
        assertNotNull(cache.get(NAME_WITHOUT_LIBRARY_NOT_LOCALIZED, null, BUNDLE_LOCALE_PREFIX, List.of()));
    }

    @Test
    void localePrefixOfDefaultLocaleIsAcceptedFromRequestBeforeAnyRender() {
        when(application.getMessageBundle()).thenReturn(MESSAGE_BUNDLE);
        when(application.getDefaultLocale()).thenReturn(Locale.FRENCH);
        requestParameters.put("loc", BUNDLE_LOCALE_PREFIX);

        assertEquals(BUNDLE_LOCALE_PREFIX, manager.findResource(LIBRARY, NAME, CONTENT_TYPE, context).getLocalePrefix());
    }

    @Test
    void localePrefixReadFromBundleAfterSeedingIsAcceptedFromRequest() {
        when(application.getMessageBundle()).thenReturn(MESSAGE_BUNDLE);
        requestParameters.put("loc", BUNDLE_LOCALE_PREFIX);
        assertNull(manager.findResource(LIBRARY, NAME, CONTENT_TYPE, context).getLocalePrefix());

        requestParameters.remove("loc");
        when(viewHandler.calculateLocale(context)).thenReturn(Locale.FRENCH);
        manager.findResource(LIBRARY, NAME, CONTENT_TYPE, context);

        when(viewHandler.calculateLocale(context)).thenReturn(Locale.ENGLISH);
        requestParameters.put("loc", BUNDLE_LOCALE_PREFIX);

        assertEquals(BUNDLE_LOCALE_PREFIX, manager.findResource(LIBRARY, NAME, CONTENT_TYPE, context).getLocalePrefix());
    }

    @Test
    void localePrefixNotFromBundleIsIgnored() {
        when(application.getMessageBundle()).thenReturn(MESSAGE_BUNDLE);
        requestParameters.put("loc", BUNDLE_LOCALE_PREFIX);

        assertNull(manager.findResource(LIBRARY, NAME, CONTENT_TYPE, context).getLocalePrefix());
    }

    @Test
    void resourceFoundWithoutLocalePrefixHasNoLocalePrefix() {
        ClasspathResourceHelper helper = new ClasspathResourceHelper();
        LibraryInfo library = new LibraryInfo(LIBRARY, null, "x", null, helper);

        ResourceInfo info = helper.findResource(library, NAME, "x", false, context);

        assertNull(info.getLocalePrefix());
        assertNull(info.getLibraryInfo().getLocalePrefix());
    }

    @ParameterizedTest
    @ValueSource(strings = { "x/..", "x\\..", "x%2F..", "x%5C..", "x\\u002f..", "x\\u005c.." })
    void nameEndingInParentSegmentIsForbidden(String name) {
        assertTrue(ResourceManager.nameContainsForbiddenSequence(name));
    }

    private Set<List<Object>> cacheKeys() {
        ArgumentCaptor<ResourceInfo> infos = ArgumentCaptor.forClass(ResourceInfo.class);
        ArgumentCaptor<String> localePrefixes = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<List<String>> contracts = ArgumentCaptor.captor();
        verify(cache, atLeastOnce()).add(infos.capture(), localePrefixes.capture(), contracts.capture());
        Set<List<Object>> keys = new HashSet<>();
        for (int i = 0; i < infos.getAllValues().size(); i++) {
            ResourceInfo info = infos.getAllValues().get(i);
            keys.add(Arrays.asList(info.name, info.libraryName, localePrefixes.getAllValues().get(i), contracts.getAllValues().get(i)));
        }
        return keys;
    }

    private abstract static class FakeFacesContext extends FacesContext {

        static void setCurrent(FacesContext context) {
            setCurrentInstance(context);
        }

    }

}

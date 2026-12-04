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

package com.sun.faces.context;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import java.lang.reflect.Method;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.faces.application.ApplicationAssociate;
import com.sun.faces.junit.LogRecords;
import com.sun.faces.lifecycle.LifecycleImpl;
import com.sun.faces.mock.MockHttpServletRequest;
import com.sun.faces.mock.MockHttpServletResponse;
import com.sun.faces.mock.MockServletContext;
import com.sun.faces.util.FacesLogger;

import jakarta.faces.FactoryFinder;
import jakarta.faces.application.ProjectStage;
import jakarta.faces.context.FacesContext;

/**
 * In Development stage, selecting a resource library contract which the application does not have logs a warning, as
 * the resources of such a contract are not served.
 */
class FacesContextImplResourceLibraryContractsTest {

    private static final Logger LOGGER = FacesLogger.CONTEXT.getLogger();
    private static final String AVAILABLE = "available";
    private static final String UNAVAILABLE = "unavailable";

    private FacesContextImpl facesContext;

    @BeforeEach
    void setUp() {
        FactoryFinder.releaseFactories();
        FactoryFinder.setFactory(FactoryFinder.RENDER_KIT_FACTORY, "com.sun.faces.mock.MockRenderKitFactory");
        facesContext = spy(new FacesContextImpl(
                new ExternalContextImpl(new MockServletContext(), new MockHttpServletRequest(), new MockHttpServletResponse()),
                new LifecycleImpl()));
        ApplicationAssociate associate = mock(ApplicationAssociate.class);
        when(associate.isAvailableResourceLibraryContract(AVAILABLE)).thenReturn(true);
        ApplicationAssociate.setCurrentInstance(associate);
    }

    @AfterEach
    void tearDown() throws Exception {
        ApplicationAssociate.setCurrentInstance(null);
        Method setCurrentInstance = FacesContext.class.getDeclaredMethod("setCurrentInstance", FacesContext.class);
        setCurrentInstance.setAccessible(true);
        setCurrentInstance.invoke(null, new Object[] { null });
        FactoryFinder.releaseFactories();
    }

    @Test
    void unavailableContractIsWarnedAboutInDevelopment() {
        doReturn(true).when(facesContext).isProjectStage(ProjectStage.Development);

        List<LogRecord> records = LogRecords.capture(LOGGER, Level.WARNING,
                () -> facesContext.setResourceLibraryContracts(List.of(AVAILABLE, UNAVAILABLE)));

        assertEquals(1, records.size());
        assertEquals(UNAVAILABLE, records.get(0).getParameters()[0]);
    }

    @Test
    void emptyContractIsNotWarnedAbout() {
        doReturn(true).when(facesContext).isProjectStage(ProjectStage.Development);

        List<LogRecord> records = LogRecords.capture(LOGGER, Level.WARNING,
                () -> facesContext.setResourceLibraryContracts(List.of("")));

        assertTrue(records.isEmpty());
    }

    @Test
    void unavailableContractIsNotWarnedAboutOutsideDevelopment() {
        doReturn(false).when(facesContext).isProjectStage(ProjectStage.Development);

        List<LogRecord> records = LogRecords.capture(LOGGER, Level.WARNING,
                () -> facesContext.setResourceLibraryContracts(List.of(UNAVAILABLE)));

        assertTrue(records.isEmpty());
    }
}

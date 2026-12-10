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

package org.glassfish.mojarra.context;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import jakarta.faces.FacesException;
import jakarta.faces.context.ExceptionHandler;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.context.PartialResponseWriter;
import jakarta.faces.context.PartialViewContext;
import jakarta.faces.event.ExceptionQueuedEvent;
import jakarta.faces.event.ExceptionQueuedEventContext;

import org.glassfish.mojarra.util.FacesLogger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * An exception during an ajax request is always logged with its own stack trace. An {@code <error>} partial response is written only while the response is not
 * yet committed, since a committed response can no longer be reset.
 */
class AjaxExceptionHandlerImplTest {

    private final Logger logger = FacesLogger.CONTEXT.getLogger();
    private final List<LogRecord> records = new ArrayList<>();
    private final Handler recorder = new Handler() {

        @Override
        public void publish(LogRecord logRecord) {
            records.add(logRecord);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }

    };

    private FacesContext facesContext;
    private ExternalContext externalContext;
    private PartialResponseWriter writer;
    private AjaxExceptionHandlerImpl handler;

    @BeforeEach
    void setUp() {
        logger.addHandler(recorder);

        facesContext = mock(FacesContext.class);
        externalContext = mock(ExternalContext.class);
        writer = mock(PartialResponseWriter.class);
        PartialViewContext partialViewContext = mock(PartialViewContext.class);
        when(facesContext.getExternalContext()).thenReturn(externalContext);
        when(facesContext.getPartialViewContext()).thenReturn(partialViewContext);
        when(partialViewContext.getPartialResponseWriter()).thenReturn(writer);

        ExceptionHandler wrapped = mock(ExceptionHandler.class);
        when(wrapped.getRootCause(any())).thenAnswer(invocation -> invocation.getArgument(0));
        handler = new AjaxExceptionHandlerImpl(wrapped);
    }

    @AfterEach
    void tearDown() {
        logger.removeHandler(recorder);
    }

    @Test
    void committedResponseLogsOriginalExceptionWithoutResetting() throws Exception {
        when(externalContext.isResponseCommitted()).thenReturn(true);
        doThrow(new IllegalStateException("Cannot call reset() after response has been committed")).when(externalContext).responseReset();
        FacesException original = new FacesException("original cause");

        queueAndHandle(original);

        verify(externalContext, never()).responseReset();
        verify(writer, never()).startError(any());
        verify(facesContext).responseComplete();
        assertEquals(List.of(original), loggedThrowables());
    }

    @Test
    void uncommittedResponseWritesErrorAndLogsOriginalException() throws Exception {
        FacesException original = new FacesException("original cause");

        queueAndHandle(original);

        verify(externalContext).responseReset();
        verify(writer).startError(FacesException.class.toString());
        verify(writer).endDocument();
        verify(facesContext).responseComplete();
        assertEquals(List.of(original), loggedThrowables());
    }

    @Test
    void completedResponseLogsOriginalExceptionWithoutWriting() throws Exception {
        when(facesContext.getResponseComplete()).thenReturn(true);
        FacesException original = new FacesException("original cause");

        queueAndHandle(original);

        verify(externalContext, never()).responseReset();
        verify(writer, never()).startDocument();
        assertEquals(List.of(original), loggedThrowables());
    }

    @Test
    void failingErrorWriteLogsOriginalExceptionBeforeWriteFailure() throws Exception {
        IOException writeFailure = new IOException("write failed");
        doThrow(writeFailure).when(writer).startDocument();
        FacesException original = new FacesException("original cause");

        queueAndHandle(original);

        verify(facesContext, never()).responseComplete();
        assertEquals(List.of(original, writeFailure), loggedThrowables());
    }

    private void queueAndHandle(Throwable exception) {
        handler.processEvent(new ExceptionQueuedEvent(facesContext, new ExceptionQueuedEventContext(facesContext, exception)));
        handler.handle();
    }

    private List<Throwable> loggedThrowables() {
        return records.stream().map(LogRecord::getThrown).filter(thrown -> thrown != null).collect(Collectors.toList());
    }

}

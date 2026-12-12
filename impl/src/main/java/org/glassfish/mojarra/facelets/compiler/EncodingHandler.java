/*
 * Copyright (c) 1997, 2020 Oracle and/or its affiliates. All rights reserved.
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

package org.glassfish.mojarra.facelets.compiler;

import java.io.IOException;
import java.util.Map;

import jakarta.faces.component.UIComponent;
import jakarta.faces.context.FacesContext;
import jakarta.faces.view.facelets.FaceletContext;
import jakarta.faces.view.facelets.FaceletHandler;

import org.glassfish.mojarra.RIConstants;
import org.glassfish.mojarra.facelets.tag.BuildTimeDecisions;
import org.glassfish.mojarra.util.HtmlUtils;

public class EncodingHandler implements FaceletHandler {

    private final FaceletHandler next;
    private final CompilationMessageHolder messageHolder;
    private final boolean unreproducibleBuild;
    private final int sourceFingerprint;

    public EncodingHandler(FaceletHandler next, CompilationMessageHolder messageHolder, boolean unreproducibleBuild, int sourceFingerprint) {
        this.next = next;
        this.messageHolder = messageHolder;
        this.unreproducibleBuild = unreproducibleBuild;
        this.sourceFingerprint = sourceFingerprint;
    }

    /**
     * @return the fingerprint of the source this facelet was compiled from: a checksum which differs once it is edited
     */
    public int getSourceFingerprint() {
        return sourceFingerprint;
    }

    @Override
    public void apply(FaceletContext ctx, UIComponent parent) throws IOException {
        FacesContext context = ctx.getFacesContext();

        if (unreproducibleBuild) {
            // This facelet holds a handler that decides what it contributes to the view by means unknown here, so
            // this build cannot be proven to reproduce what a later one would build.
            BuildTimeDecisions.markUnreproducible(context);
        }

        Map<Object, Object> ctxAttributes = context.getAttributes();
        ctxAttributes.put("facelets.compilationMessages", messageHolder);
        next.apply(ctx, parent);
        ctxAttributes.remove("facelets.compilationMessages");
        messageHolder.processCompilationMessages(ctx.getFacesContext());
        if (!ctxAttributes.containsKey(RIConstants.FACELETS_ENCODING_KEY)) {
            ctxAttributes.put(RIConstants.FACELETS_ENCODING_KEY, getEncoding(context));
        }
    }

    /**
     * The compiled facelet is shared by all requests, so the encoding is taken from the request which applies it, never kept in the facelet.
     *
     * @param context the current faces context
     * @return the request character encoding if it is supported, or else UTF-8
     */
    private static String getEncoding(FacesContext context) {
        return HtmlUtils.getSupportedEncoding(context.getExternalContext().getRequestCharacterEncoding());
    }

    public static CompilationMessageHolder getCompilationMessageHolder(FaceletContext ctx) {

        return (CompilationMessageHolder) ctx.getFacesContext().getAttributes().get("facelets.compilationMessages");

    }

}

/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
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

package org.glassfish.mojarra.facelets.tag.jstl.core;

import java.io.IOException;

import jakarta.faces.component.UIComponent;
import jakarta.faces.view.facelets.FaceletContext;
import jakarta.faces.view.facelets.TagAttribute;
import jakarta.faces.view.facelets.TagConfig;

import org.glassfish.mojarra.facelets.tag.DecidingTagHandler;

/**
 * @author Jacob Hookom
 */
public final class CatchHandler extends DecidingTagHandler {

    private final TagAttribute var;

    /**
     * @param config
     */
    public CatchHandler(TagConfig config) {
        super(config);
        var = getAttribute("var");
    }

    @Override
    protected boolean isDeciding() {
        return true;
    }

    /**
     * Applies the body and catches what it throws. Where the body was cut short when the view was rendered, its tags decide for themselves rather than replay,
     * so that the restore cuts it short at the same point. That holds as long as what threw still throws during the restore, which state of the request need
     * not.
     */
    @Override
    protected void applyDecision(FaceletContext ctx, UIComponent parent) throws IOException {
        markUnreproducibleBuild(ctx);
        String key = decisionKey(ctx);
        boolean caughtWhenRendered = Boolean.TRUE.equals(replayBuildTimeDecision(ctx, key, Boolean.class));
        boolean caught = false;

        if (caughtWhenRendered) {
            pauseBuildTimeDecisionReplay(ctx);
        }

        try {
            nextHandler.apply(ctx, parent);
        }
        catch (Exception e) {
            caught = true;
            if (var != null) {
                ctx.setAttribute(var.getValue(ctx), e);
            }
        }
        finally {
            if (caughtWhenRendered) {
                resumeBuildTimeDecisionReplay(ctx);
            }
        }

        saveBuildTimeDecision(ctx, key, caught);
    }

}

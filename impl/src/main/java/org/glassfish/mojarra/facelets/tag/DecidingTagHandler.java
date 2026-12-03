/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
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
package org.glassfish.mojarra.facelets.tag;

import java.io.IOException;

import jakarta.faces.component.UIComponent;
import jakarta.faces.view.facelets.FaceletContext;
import jakarta.faces.view.facelets.TagConfig;

import org.glassfish.mojarra.facelets.tag.faces.IterationIdManager;

/**
 * A tag handler which decides at build time what it applies, as {@code c:if} does. While what it applies can differ between two builds of a view, it applies it
 * inside an id section, which it opens before it decides anything. The ids of whatever it applies are then counted apart from those of its siblings, so that a
 * sibling generates the same id whether or not this handler applied anything.
 */
public abstract class DecidingTagHandler extends TagHandlerImpl {

    protected DecidingTagHandler(TagConfig config) {
        super(config);
    }

    @Override
    public final void apply(FaceletContext ctx, UIComponent parent) throws IOException {
        if (!isDeciding()) {
            applyDecision(ctx, parent);
            return;
        }

        IterationIdManager.startSection(ctx, tagId);

        try {
            applyDecision(ctx, parent);
        }
        finally {
            IterationIdManager.stopSection(ctx);
        }
    }

    /**
     * @param ctx the context of the current build
     * @return the key under which this handler saves and replays its decision, or {@code null} when it decides nothing
     */
    protected final String decisionKey(FaceletContext ctx) {
        return isDeciding() ? buildTimeDecisionKey(ctx) : null;
    }

    /**
     * @return whether what this handler applies can differ between two builds of a view
     */
    protected abstract boolean isDeciding();

    /**
     * Decides what to apply, and applies it.
     *
     * @param ctx the context of the current build
     * @param parent the parent to apply to
     * @throws IOException when applying fails
     */
    protected abstract void applyDecision(FaceletContext ctx, UIComponent parent) throws IOException;

}

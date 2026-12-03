/*
 * Copyright (c) 2021, 2026 Contributors to the Eclipse Foundation.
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

package org.glassfish.mojarra.facelets.tag.faces;

import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.Set;

import jakarta.faces.view.facelets.FaceletContext;

import org.glassfish.mojarra.facelets.FaceletContextImplBase;

public class IterationIdManager {

    /**
     * Registers a literal Id with this manager and determines whether the same Id has been seen before
     *
     * @param ctx Facelets Context
     * @param id literal Id
     * @return true if the same Id is already being tracked, false otherwise
     */
    public static boolean registerLiteralId(FaceletContext ctx, String id) {
        Set<String> trackedIds = _getStackOfTrackedIds(ctx).peek();

        if (trackedIds == null) {
            return false;
        }

        if (trackedIds.contains(id)) {
            return true;
        }

        trackedIds.add(id);
        return false;
    }

    /**
     * Returns the key which tells the iteration a tag is about to start apart from the other iterations started where the tag is applied. Generating it counts
     * an application of the tag, so every build must generate it for the same applications, also for one which does not go on to iterate the body.
     *
     * @param ctx Facelets Context
     * @param tagId the tag id of the iterating tag
     * @return the key to pass to {@link #startIteration(FaceletContext, String)}
     */
    public static String iterationKey(FaceletContext ctx, String tagId) {
        FaceletContextImplBase context = rowCountingContext(ctx);
        return context != null ? context.iterationKey(tagId) : null;
    }

    /**
     * Starts an iteration over the body of a tag, inside the current one if any.
     *
     * @param ctx Facelets Context
     * @param key the key {@link #iterationKey(FaceletContext, String)} generated for the iterating tag
     */
    public static void startIteration(FaceletContext ctx, String key) {
        Deque<Set<String>> stack = _getStackOfTrackedIds(ctx);

        // Reuse existing set of Ids if we are already tracking them for the parent iteration
        Set<String> current = stack.peek();

        if (current == null) {
            current = new HashSet<>();
        }

        stack.push(current);

        FaceletContextImplBase context = rowCountingContext(ctx);
        if (context != null) {
            context.startIteration(key);
        }
    }

    /**
     * Starts the id section of a tag which decides at build time what it applies, before it decides anything. The ids of whatever the tag applies are then
     * counted apart from those of its siblings, so that a sibling generates the same id whether or not the tag applied anything. The section counts as an
     * iteration of one row.
     * <p>
     * A tag handler of another library which decides at build time what it applies opens a section too, with its own tag id, on every application and before it
     * decides anything, and stops it in a {@code finally}.
     *
     * @param ctx Facelets Context
     * @param tagId the tag id of the deciding tag
     */
    public static void startSection(FaceletContext ctx, String tagId) {
        FaceletContextImplBase context = rowCountingContext(ctx);
        if (context != null) {
            context.startIteration(context.iterationKey(tagId));
            context.startIterationRow(0);
        }
    }

    /**
     * Stops the section {@link #startSection(FaceletContext, String)} started.
     *
     * @param ctx Facelets Context
     */
    public static void stopSection(FaceletContext ctx) {
        FaceletContextImplBase context = rowCountingContext(ctx);
        if (context != null) {
            context.stopIteration();
        }
    }

    /**
     * Starts a row of the iteration {@link #startIteration(FaceletContext, String)} started, so that the tags applied for it generate the unique ids of that
     * row.
     *
     * @param ctx Facelets Context
     * @param row the zero based number of the row among those the iteration walks
     */
    public static void startRow(FaceletContext ctx, int row) {
        FaceletContextImplBase context = rowCountingContext(ctx);
        if (context != null) {
            context.startIterationRow(row);
        }
    }

    public static void stopIteration(FaceletContext ctx) {
        _getStackOfTrackedIds(ctx).pop();

        FaceletContextImplBase context = rowCountingContext(ctx);
        if (context != null) {
            context.stopIteration();
        }
    }

    private static FaceletContextImplBase rowCountingContext(FaceletContext ctx) {
        return ctx instanceof FaceletContextImplBase ? (FaceletContextImplBase) ctx : null;
    }

    public static void startNamingContainer(FaceletContext ctx) {
        // Push null on the stack to suspend Id tracking
        _getStackOfTrackedIds(ctx).push(null);
    }

    public static void stopNamingContainer(FaceletContext ctx) {
        _getStackOfTrackedIds(ctx).pop();
    }

    @SuppressWarnings("unchecked")
    static boolean isIterating(FaceletContext context) {
        Deque<Set<String>> iterationIds = (Deque<Set<String>>) context.getAttribute(_STACK_OF_TRACKED_IDS);
        return iterationIds != null && iterationIds.peek() != null;
    }

    @SuppressWarnings("unchecked")
    private static Deque<Set<String>> _getStackOfTrackedIds(FaceletContext ctx) {
        Deque<Set<String>> stack = (Deque<Set<String>>) ctx.getAttribute(_STACK_OF_TRACKED_IDS);
        if (stack == null) {
            stack = new LinkedList<>();
            ctx.setAttribute(_STACK_OF_TRACKED_IDS, stack);
        }
        return stack;
    }

    private static final String _STACK_OF_TRACKED_IDS = "org.glassfish.mojarra.facelets.tag.js._TRACKED_IDS";

}

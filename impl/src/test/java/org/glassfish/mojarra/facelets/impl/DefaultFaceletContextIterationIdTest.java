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
package org.glassfish.mojarra.facelets.impl;

import static java.util.stream.Collectors.toList;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.function.IntPredicate;
import java.util.function.Predicate;

import jakarta.el.ELContext;
import jakarta.faces.context.FacesContext;

import org.glassfish.mojarra.facelets.tag.faces.IterationIdManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Inside an iteration a context generates ids of the form {@code prefix_base[_count][_i<key>...][-repeat]}, the same from the tag id and from the tag's slot,
 * and all distinct within the build: the count of the row, the keys which the tags of the iterations generated where they were applied, and the repeat number
 * of a tag applied more than once for the same row. A context which an include creates inside an iteration gets the prefix of its row, and generates its ids in
 * that row as {@code prefix_base[-repeat]}, as the prefix carries the row. A sibling after an iteration or a deciding tag generates the same id whichever rows
 * or branches the build skips.
 */
class DefaultFaceletContextIterationIdTest {

    private static final String SLOTTED = "s";
    private static final String UNSLOTTED = "u";
    private static final String FOREACH = "f";
    private static final String DECIDING = "c";
    private static final String LABEL_SEPARATOR = ":";
    private static final int DEPTH = 6;
    private static final int ROWS = 3;

    private FacesContext faces;
    private DefaultFacelet facelet;
    private DefaultFaceletContext context;
    private int slot;
    private String prefix;

    @BeforeEach
    void setUp() {
        faces = mock(FacesContext.class);
        when(faces.getAttributes()).thenReturn(new HashMap<>());
        when(faces.getELContext()).thenReturn(mock(ELContext.class));
        facelet = facelet("test.xhtml");
        context = new DefaultFaceletContext(faces, facelet);
        slot = facelet.getIdSlot(SLOTTED);
        prefix = context.generateUniqueId("p").replace("_p", "");
    }

    @Test
    void anIncludeAfterADecidingTagGeneratesTheSameIdWhetherOrNotTheTagIncludedIt() {
        DefaultFacelet included = facelet("row.xhtml");

        assertEquals(
            includeAfterDecidingTag(context, included, true),
            includeAfterDecidingTag(new DefaultFaceletContext(faces, facelet), included, false)
        );
    }

    @Test
    void rowsPathsAndRepeatsMakeTheIdsOfOneBuildDistinct() {
        List<String> generated = new ArrayList<>();
        start(context, FOREACH);

        for (int outer = 0; outer < 2; outer++) {
            context.startIterationRow(outer);
            generated.add(slotted());
            generated.add(slotted());
            generated.add(unslotted());
            start(context, FOREACH);

            for (int inner = 0; inner < 2; inner++) {
                context.startIterationRow(inner);
                generated.add(slotted());
                generated.add(slotted());
                generated.add(unslotted());
            }

            context.stopIteration();
        }

        context.stopIteration();
        generated.add(slotted());
        generated.add(unslotted());

        String outer = "_if_0_0";
        String row0 = outer + "_if_0_0";
        String row1 = outer + "_if_1_0";
        assertEquals(
            List.of(
                prefix + "_s" + outer, prefix + "_s" + outer + "-1", prefix + "_u" + outer,
                prefix + "_s" + row0, prefix + "_s" + row0 + "-1", prefix + "_u" + row0,
                prefix + "_s_1" + row0, prefix + "_s_1" + row0 + "-1", prefix + "_u_1" + row0,
                prefix + "_s_1" + outer, prefix + "_s_1" + outer + "-1", prefix + "_u_1" + outer,
                prefix + "_s" + row1, prefix + "_s" + row1 + "-1", prefix + "_u" + row1,
                prefix + "_s_1" + row1, prefix + "_s_1" + row1 + "-1", prefix + "_u_1" + row1,
                prefix + "_s", prefix + "_u"
            ), generated
        );
        assertEquals(generated.size(), new HashSet<>(generated).size(), "all distinct");
    }

    @Test
    void anIncludedRowGetsThePrefixOfItsRowWhicheverRowsAreSkipped() {
        DefaultFacelet included = facelet("row.xhtml");
        List<String> allRows = includedIds(included, context, row -> true);
        List<String> lastRow = includedIds(included, new DefaultFaceletContext(faces, facelet), row -> row == ROWS - 1);

        assertEquals(ROWS, new HashSet<>(allRows).size(), "every row its own prefix");
        assertEquals(List.of(allRows.get(ROWS - 1)), lastRow);
    }

    @Test
    void anIncludeWhoseIdsAreAllInADecidingTagLeavesTheIdsOfTheNextIncludeAlone() {
        DefaultFacelet included = facelet("row.xhtml");

        assertEquals(
            includeAfterIncludeWithDecidingTag(context, included, true),
            includeAfterIncludeWithDecidingTag(new DefaultFaceletContext(faces, facelet), included, false)
        );
    }

    @Test
    void anIdInTheRowItsContextWasCreatedInCarriesTheRowInThePrefixOnly() {
        DefaultFacelet included = facelet("row.xhtml");
        start(context, FOREACH);
        context.startIterationRow(1);
        DefaultFaceletContext item = new DefaultFaceletContext(context, included);
        String first = item.generateUniqueId(UNSLOTTED);
        String second = item.generateUniqueId(UNSLOTTED);
        context.stopIteration();

        assertTrue(first.endsWith("_" + UNSLOTTED), first);
        assertEquals(first + "-1", second);
    }

    @Test
    void anIncludeAfterAnIterationGeneratesTheSameIdWhicheverRowsTheIterationIncludedIt() {
        DefaultFacelet included = facelet("row.xhtml");
        includedIds(included, context, row -> true);
        String afterAllRows = new DefaultFaceletContext(context, included).generateUniqueId(UNSLOTTED);

        DefaultFaceletContext build = new DefaultFaceletContext(faces, facelet);
        includedIds(included, build, row -> false);
        String afterNoRows = new DefaultFaceletContext(build, included).generateUniqueId(UNSLOTTED);

        assertEquals(afterAllRows, afterNoRows);
    }

    @Test
    void siblingNestedIterationsIncludingTheSameFaceletGenerateDistinctIds() {
        List<String> generated = siblingIncludeIds(context, loop -> true).stream()
            .map(id -> id.substring(id.indexOf(LABEL_SEPARATOR) + 1)).collect(toList());

        assertEquals(generated.size(), new HashSet<>(generated).size(), "all distinct: " + generated);
    }

    @Test
    void aNestedIterationKeepsItsIdsWhenASiblingIterationIsSkipped() {
        List<String> all = siblingIncludeIds(context, loop -> true);
        DefaultFaceletContext build = new DefaultFaceletContext(faces, facelet);
        List<String> withoutFirst = siblingIncludeIds(build, loop -> !loop.equals("a"));

        assertEquals(all.stream().filter(id -> !id.startsWith(labeled("a", ""))).collect(toList()), withoutFirst);
    }

    @Test
    void includesOnBothSidesOfANestedIterationIncludingTheSameFaceletGenerateDistinctIds() {
        DefaultFacelet included = facelet("row.xhtml");
        List<String> generated = new ArrayList<>();
        start(context, FOREACH);
        context.startIterationRow(0);
        generated.add(new DefaultFaceletContext(context, included).generateUniqueId(UNSLOTTED));
        start(context, "g");
        context.startIterationRow(0);
        generated.add(new DefaultFaceletContext(context, included).generateUniqueId(UNSLOTTED));
        context.stopIteration();
        generated.add(new DefaultFaceletContext(context, included).generateUniqueId(UNSLOTTED));
        context.stopIteration();

        assertEquals(generated.size(), new HashSet<>(generated).size(), "all distinct: " + generated);
    }

    @Test
    void anIdGrowsByTheSameLengthPerLevelOfNestedIterationsInIncludes() {
        DefaultFacelet included = facelet("node.xhtml");
        List<Integer> lengths = new ArrayList<>();
        DefaultFaceletContext level = context;

        for (int depth = 0; depth < DEPTH; depth++) {
            start(level, FOREACH);
            level.startIterationRow(1);
            level = new DefaultFaceletContext(level, included);
            String id = level.generateUniqueId(UNSLOTTED);
            lengths.add(id.length() - id.indexOf('_'));
        }

        for (int depth = 2; depth < DEPTH; depth++) {
            assertEquals(
                lengths.get(1) - lengths.get(0), lengths.get(depth) - lengths.get(depth - 1),
                "growth at depth " + depth + " of " + lengths
            );
        }
    }

    /**
     * Applies an outermost iteration whose every row holds the sibling nested iterations "a", "b" and "c". Each row of those includes the same Facelet twice,
     * and "c" also holds a deeper nested iteration including it once more.
     */
    private List<String> siblingIncludeIds(DefaultFaceletContext outer, Predicate<String> applied) {
        DefaultFacelet included = facelet("item.xhtml");
        int includedSlot = included.getIdSlot(SLOTTED);
        List<String> generated = new ArrayList<>();
        start(outer, FOREACH);

        for (int outerRow = 0; outerRow < ROWS; outerRow++) {
            outer.startIterationRow(outerRow);

            for (String loop : List.of("a", "b", "c")) {
                if (!applied.test(loop)) {
                    continue;
                }

                start(outer, loop);

                for (int row = 0; row < ROWS; row++) {
                    outer.startIterationRow(row);

                    for (int include = 0; include < 2; include++) {
                        DefaultFaceletContext item = new DefaultFaceletContext(outer, included);
                        generated.add(labeled(loop, item.generateUniqueId(SLOTTED, included, includedSlot)));
                        generated.add(labeled(loop, item.generateUniqueId(UNSLOTTED)));
                    }

                    if (loop.equals("c")) {
                        start(outer, "d");

                        for (int deeper = 0; deeper < ROWS; deeper++) {
                            outer.startIterationRow(deeper);
                            DefaultFaceletContext item = new DefaultFaceletContext(outer, included);
                            generated.add(labeled(loop, item.generateUniqueId(SLOTTED, included, includedSlot)));
                        }

                        outer.stopIteration();
                    }
                }

                outer.stopIteration();
            }
        }

        outer.stopIteration();
        return generated;
    }

    private List<String> includedIds(DefaultFacelet included, DefaultFaceletContext outer, IntPredicate applied) {
        List<String> generated = new ArrayList<>();
        start(outer, FOREACH);

        for (int row = 0; row < ROWS; row++) {
            outer.startIterationRow(row);

            if (applied.test(row)) {
                generated.add(new DefaultFaceletContext(outer, included).generateUniqueId(UNSLOTTED));
            }
        }

        outer.stopIteration();
        return generated;
    }

    private static String includeAfterDecidingTag(
        DefaultFaceletContext build, DefaultFacelet included,
        boolean applied
    )
    {
        IterationIdManager.startSection(build, DECIDING);
        if (applied) {
            new DefaultFaceletContext(build, included).generateUniqueId(UNSLOTTED);
        }
        IterationIdManager.stopSection(build);
        return new DefaultFaceletContext(build, included).generateUniqueId(UNSLOTTED);
    }

    private static String includeAfterIncludeWithDecidingTag(
        DefaultFaceletContext build, DefaultFacelet included,
        boolean applied
    )
    {
        DefaultFaceletContext first = new DefaultFaceletContext(build, included);
        IterationIdManager.startSection(first, DECIDING);
        if (applied) {
            first.generateUniqueId(UNSLOTTED);
        }
        IterationIdManager.stopSection(first);
        return new DefaultFaceletContext(build, included).generateUniqueId(UNSLOTTED);
    }

    @Test
    void anIdInASectionOnFirstRowsIsServedFromTheCache() {
        assertSame(slottedInSection(context, 0), slottedInSection(new DefaultFaceletContext(faces, facelet), 0));
    }

    @Test
    void anIdInASectionOnALaterRowIsBuilt() {
        String first = slottedInSection(context, 1);
        String second = slottedInSection(new DefaultFaceletContext(faces, facelet), 1);

        assertEquals(first, second);
        assertNotSame(first, second);
    }

    @Test
    void theRowsOfAnIterationLeaveTheCacheToTheIdsOfTheStructure() {
        DefaultFacelet included = facelet("row.xhtml");

        assertSame(
            includeAfterManyRows(context, included),
            includeAfterManyRows(new DefaultFaceletContext(faces, facelet), included)
        );
    }

    @Test
    void theIdsOfEverySectionOfAFaceletShareTheCacheOfItsPrefix() {
        assertSame(slottedInManySections(context), slottedInManySections(new DefaultFaceletContext(faces, facelet)));
    }

    @Test
    void aCachedIdServesOnlyTheIterationItWasBuiltFor() {
        String outside = slotted();
        DefaultFaceletContext build = new DefaultFaceletContext(faces, facelet);
        IterationIdManager.startSection(build, DECIDING);
        String inside = build.generateUniqueId(SLOTTED, facelet, slot);
        IterationIdManager.stopSection(build);

        assertEquals(outside + "_ic_0_0", inside);
    }

    @Test
    void aFaceletNestedInItselfCountsTheSameInItsFirstBuildAsInLaterOnes() {
        DefaultFacelet nesting = facelet("nesting.xhtml");

        assertEquals(
            nestedIds(new DefaultFaceletContext(faces, nesting), nesting),
            nestedIds(new DefaultFaceletContext(faces, nesting), nesting)
        );
    }

    private static List<String> nestedIds(DefaultFaceletContext outer, DefaultFacelet nesting) {
        DefaultFaceletContext inner = new DefaultFaceletContext(outer, nesting);
        return List.of(
            slotted(outer, nesting, "a"), slotted(inner, nesting, "a"), slotted(inner, nesting, "b"),
            slotted(outer, nesting, "b")
        );
    }

    private static String slotted(DefaultFaceletContext build, DefaultFacelet owner, String tagId) {
        return build.generateUniqueId(tagId, owner, owner.getIdSlot(tagId));
    }

    @Test
    void aCachedIdServesNoOtherIterationOfTheSameLength() {
        List<String> first = slottedInTwoApplicationsOfASection(context);
        List<String> second = slottedInTwoApplicationsOfASection(new DefaultFaceletContext(faces, facelet));

        assertEquals(2, new HashSet<>(first).size(), "distinct: " + first);
        assertEquals(first, second);
    }

    private List<String> slottedInTwoApplicationsOfASection(DefaultFaceletContext build) {
        List<String> generated = new ArrayList<>();

        for (int application = 0; application < 2; application++) {
            IterationIdManager.startSection(build, DECIDING);
            generated.add(build.generateUniqueId(SLOTTED, facelet, slot));
            IterationIdManager.stopSection(build);
        }

        return generated;
    }

    private String slottedInManySections(DefaultFaceletContext build) {
        String id = null;

        for (int section = 0; section <= FirstIdCache.MAX_PREFIXES; section++) {
            IterationIdManager.startSection(build, DECIDING + section);
            id = build.generateUniqueId(SLOTTED + section, facelet, facelet.getIdSlot(SLOTTED + section));
            IterationIdManager.stopSection(build);
        }

        return id;
    }

    private String slottedInSection(DefaultFaceletContext build, int row) {
        start(build, FOREACH);
        build.startIterationRow(row);
        IterationIdManager.startSection(build, DECIDING);
        String id = build.generateUniqueId(SLOTTED, facelet, slot);
        IterationIdManager.stopSection(build);
        build.stopIteration();
        return id;
    }

    private static String includeAfterManyRows(DefaultFaceletContext build, DefaultFacelet included) {
        int includedSlot = included.getIdSlot(SLOTTED);
        start(build, FOREACH);

        for (int row = 0; row < FirstIdCache.MAX_PREFIXES + 1; row++) {
            build.startIterationRow(row);
            new DefaultFaceletContext(build, included).generateUniqueId(SLOTTED, included, includedSlot);
        }

        build.stopIteration();
        return new DefaultFaceletContext(build, included).generateUniqueId(SLOTTED, included, includedSlot);
    }

    private static DefaultFacelet facelet(String alias) {
        return new DefaultFacelet(mock(DefaultFaceletFactory.class), null, null, alias, null);
    }

    private static void start(DefaultFaceletContext context, String tagId) {
        context.startIteration(context.iterationKey(tagId));
    }

    private static String labeled(String loop, String id) {
        return loop + LABEL_SEPARATOR + id;
    }

    private String slotted() {
        return context.generateUniqueId(SLOTTED, facelet, slot);
    }

    private String unslotted() {
        return context.generateUniqueId(UNSLOTTED);
    }

}

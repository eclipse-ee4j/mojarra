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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Inside an iteration a tag generates its id from the row it is applied for, under the path of the keys of the iterations it is in, so that the same row gets
 * the same id in every build of a view, whichever rows a build skips. The key of an iteration tells apart every application of its tag where it is applied, and
 * a tag applied twice for one row is told apart by a repeat number. A nested iteration hands the counts of the enclosing row back when it stops.
 */
class IterationIdsTest {

    private static final int SLOT = 0;
    private static final int SLOT_COUNT = 1;
    private static final String BASE = "j_id1";
    private static final String KEY = "f";
    private static final Integer PREFIX_HASH = 42;

    private DefaultFacelet facelet;
    private IterationIds iterationIds;

    @BeforeEach
    void setUp() {
        facelet = new DefaultFacelet(mock(DefaultFaceletFactory.class), null, null, "test.xhtml", null);
        iterationIds = new IterationIds();
    }

    @Test
    void aKeyOutsideAnIterationCountsTheApplicationsOfItsTag() {
        assertEquals("f_0_0", iterationIds.key(KEY));
        assertEquals("f_1_0", iterationIds.key(KEY));
    }

    @Test
    void aKeyInsideAnIterationTellsApartEveryApplicationOfItsTagInARow() {
        iterationIds.start(iterationIds.key("o"));
        iterationIds.row(0);

        assertEquals("f_0_0", iterationIds.key(KEY));
        assertEquals("f_0_1", iterationIds.key(KEY));

        iterationIds.row(1);

        assertEquals("f_1_0", iterationIds.key(KEY));

        iterationIds.stop();
    }

    @Test
    void aRowCountsByItsRowUnderThePathOfItsKey() {
        assertEquals("_if_0_0:0 _if_0_0:1 _if_0_0:2", iterate(KEY + "_0_0", 3, row -> true));
    }

    @Test
    void theSameRowCountsTheSameWhicheverRowsAreSkipped() {
        assertEquals("_if:2 _if:3", iterate(KEY, 4, row -> row >= 2));
        assertEquals("_if:1 _if:3", iterate(KEY, 4, row -> row % 2 == 1));
    }

    @Test
    void aNestedIterationAppendsItsKeyToThePath() {
        iterationIds.start("a_0_0");
        iterationIds.row(1);
        iterationIds.start("b_1_0");

        assertEquals("_ia_0_0_ib_1_0", iterationIds.path());

        iterationIds.stop();
        iterationIds.stop();
    }

    @Test
    void siblingNestedIterationsInOneEnclosingRowCountTheSameSlotAndPrefixUnderTheirOwnKeys() {
        List<String> generated = new ArrayList<>();
        iterationIds.start(KEY);
        iterationIds.row(0);

        for (String key : List.of("a", "b")) {
            iterationIds.start(key);

            for (int row = 0; row < 2; row++) {
                iterationIds.row(row);
                generated.add("slot" + iterationIds.count(facelet, SLOT_COUNT, SLOT) + iterationIds.path());
                generated.add("prefix" + iterationIds.countPrefix(PREFIX_HASH) + iterationIds.path());
            }

            iterationIds.stop();
        }

        iterationIds.stop();

        assertEquals(
            List.of(
                "slot0_if_ia", "prefix0_if_ia", "slot1_if_ia", "prefix1_if_ia",
                "slot0_if_ib", "prefix0_if_ib", "slot1_if_ib", "prefix1_if_ib"
            ), generated
        );
    }

    @Test
    void aTagAppliedTwiceForOneRowRepeatsItsCount() {
        iterationIds.start(KEY);
        iterationIds.row(0);

        assertEquals(0, iterationIds.count(facelet, SLOT_COUNT, SLOT));
        assertEquals(0, iterationIds.repeat());
        assertEquals(0, iterationIds.count(facelet, SLOT_COUNT, SLOT));
        assertEquals(1, iterationIds.repeat(), "the second application is told apart by its repeat");

        iterationIds.row(1);

        assertEquals(1, iterationIds.count(facelet, SLOT_COUNT, SLOT));
        assertEquals(0, iterationIds.repeat(), "a next row starts without repeat");

        iterationIds.stop();
    }

    @Test
    void aTagIdCountsByRowLikeASlot() {
        iterationIds.start(KEY);
        iterationIds.row(2);

        assertEquals(2, iterationIds.count(BASE));
        assertEquals(0, iterationIds.repeat());
        assertEquals(2, iterationIds.count(BASE));
        assertEquals(1, iterationIds.repeat());

        iterationIds.stop();
    }

    @Test
    void aNestedIterationHandsTheCountOfTheEnclosingRowBack() {
        iterationIds.start(KEY);
        iterationIds.row(0);

        assertEquals(0, iterationIds.count(facelet, SLOT_COUNT, SLOT));
        assertEquals(0, iterationIds.count(BASE));

        iterationIds.start("g");
        iterationIds.row(0);
        iterationIds.count(facelet, SLOT_COUNT, SLOT);
        iterationIds.count(BASE);
        iterationIds.stop();

        assertEquals(0, iterationIds.count(facelet, SLOT_COUNT, SLOT));
        assertEquals(1, iterationIds.repeat(), "the slot goes on repeating where the enclosing row was");
        assertEquals(0, iterationIds.count(BASE));
        assertEquals(1, iterationIds.repeat(), "the tag id goes on repeating where the enclosing row was");

        iterationIds.stop();
    }

    @Test
    void aDeeperNestedIterationHandsTheCountOfAnOuterRowBack() {
        iterationIds.start(KEY);
        iterationIds.row(0);
        iterationIds.count(facelet, SLOT_COUNT, SLOT);
        iterationIds.count(BASE);

        iterationIds.start("g");
        iterationIds.row(0);

        for (int deeper = 0; deeper < 2; deeper++) {
            iterationIds.start("h" + deeper);
            iterationIds.row(0);
            iterationIds.count(facelet, SLOT_COUNT, SLOT);
            iterationIds.count(BASE);
            iterationIds.stop();
        }

        iterationIds.stop();

        assertEquals(0, iterationIds.count(facelet, SLOT_COUNT, SLOT));
        assertEquals(1, iterationIds.repeat(), "the slot goes on repeating where the outer row was");
        assertEquals(0, iterationIds.count(BASE));
        assertEquals(1, iterationIds.repeat(), "the tag id goes on repeating where the outer row was");

        iterationIds.stop();
    }

    @Test
    void aNestedIterationHandsTheCountBackAfterTheFaceletReservedMoreSlots() {
        iterationIds.start(KEY);
        iterationIds.row(0);
        iterationIds.count(facelet, SLOT_COUNT, SLOT);

        iterationIds.start("g");
        iterationIds.row(0);
        iterationIds.count(facelet, SLOT_COUNT, SLOT);
        iterationIds.count(facelet, SLOT_COUNT + 1, SLOT + 1);
        iterationIds.stop();

        assertEquals(0, iterationIds.count(facelet, SLOT_COUNT + 1, SLOT));
        assertEquals(1, iterationIds.repeat(), "the slot goes on repeating where the enclosing row was");

        iterationIds.stop();
    }

    @Test
    void siblingIterationsOfARecursiveTagGetDistinctKeys() {
        iterationIds.start("o");
        iterationIds.row(0);
        String first = iterationIds.key(KEY);

        iterationIds.start(first);
        iterationIds.row(0);
        iterationIds.key(KEY);
        iterationIds.stop();

        assertEquals("f_0_0", first);
        assertEquals("f_0_1", iterationIds.key(KEY));

        iterationIds.stop();
    }

    private String iterate(String key, int rows, IntPredicate applied) {
        StringBuilder counts = new StringBuilder();
        iterationIds.start(key);

        for (int row = 0; row < rows; row++) {
            iterationIds.row(row);

            if (applied.test(row)) {
                counts.append(iterationIds.path()).append(':').append(iterationIds.count(facelet, SLOT_COUNT, SLOT))
                    .append(' ');
            }
        }

        iterationIds.stop();
        return counts.toString().trim();
    }

}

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
package com.sun.faces.facelets.impl;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Counts, per row of an iteration, the unique ids of the tags in its body, so that a tag generates the same id for the
 * same row in every build of a view, whichever rows and branches the build skips.
 * <p>
 * Besides a {@code c:forEach}, every tag which decides at build time what it applies, as {@code c:if} or
 * {@code ui:include} does, counts its body as an iteration of one row. Whatever such a tag applies is then counted
 * apart from its siblings, so that a sibling counts the same whether or not the tag applied anything.
 * <p>
 * Outside an iteration a tag's n-th application generates its n-th id. Inside an iteration, the application for row r
 * generates count r, qualified by the {@link #path() path} of the iteration: the path of the enclosing iteration plus
 * the {@link #key(String) key} its tag generated where it was applied. A tag applied more than once for the same row
 * generates a {@link #repeat() repeat number} beside the row's id.
 * <p>
 * The prefix of a context created inside an iteration, as an include, a template, an insert, a composite component
 * or a tag file creates one, is counted the same way, per row.
 * <p>
 * A nested iteration which counts a tag or prefix the enclosing row counts too keeps the count of that row aside, and
 * hands it back when it stops, so that the enclosing row goes on counting where it was.
 * <p>
 * One instance serves a whole build, shared by every context of the chain like the counters it advances.
 */
final class IterationIds {

    private static final int EPOCH = 0;
    private static final int ROW = 1;
    private static final int REPEAT = 2;
    private static final int FIELDS = 3;

    private static final int NO_ROW = -1;

    /**
     * What {@link #currentRow()} returns outside an iteration.
     */
    static final long NO_ROW_ID = -1;

    private static final String ITERATION_PATH_SEPARATOR = "_i";
    private static final char KEY_SEPARATOR = '_';

    private final Map<String, Integer> rootKeys = new HashMap<>();
    private final KeyedCounter<String> keyStates = new KeyedCounter<>();
    private final KeyedCounter<String> idStates = new KeyedCounter<>();
    private final KeyedCounter<Integer> prefixStates = new KeyedCounter<>();
    private final Map<DefaultFacelet, int[]> slotStates = new IdentityHashMap<>();

    private DefaultFacelet cachedOwner;
    private int[] cachedState;
    private Iteration iteration;
    private int epochs;
    private int repeat;

    /**
     * @return whether an iteration is applying its body
     */
    boolean isIterating() {
        return iteration != null;
    }

    /**
     * Returns the key which tells the iteration a tag is about to start apart from the other iterations started where
     * it is applied, as {@code tagId_count_repeat}. Every field is always present, so that a key ends in neither a
     * {@code -repeat} nor an optional count, and a path of keys reads back one way only.
     *
     * @param tagId the tag id of the iterating tag
     * @return the key of the iteration
     */
    String key(String tagId) {
        int count;

        if (iteration == null) {
            Integer last = rootKeys.get(tagId);
            count = last == null ? 0 : last + 1;
            rootKeys.put(tagId, count);
            repeat = 0;
        } else {
            count = count(keyStates, tagId);
        }

        return tagId + KEY_SEPARATOR + count + KEY_SEPARATOR + repeat;
    }

    /**
     * @return what tells the current row of the current iteration apart from every other row of the build, or
     *         {@link #NO_ROW_ID} outside an iteration
     */
    long currentRow() {
        return iteration == null ? NO_ROW_ID : (long) iteration.epoch << Integer.SIZE | iteration.row;
    }

    /**
     * @return whether the current row and every row enclosing it are first rows, which holds outside an iteration
     */
    boolean isInFirstRows() {
        return iteration == null || iteration.inFirstRows;
    }

    /**
     * Starts an iteration, inside the current one if any.
     *
     * @param key the {@link #key(String) key} of the iteration
     */
    void start(String key) {
        iteration = new Iteration(iteration, ++epochs, key);
    }

    /**
     * Starts a row of the current iteration.
     *
     * @param row the zero based number of the row among those the iteration walks, ascending
     */
    void row(int row) {
        iteration.row = row;
        iteration.inFirstRows = row == 0 && (iteration.outer == null || iteration.outer.inFirstRows);
    }

    /**
     * Stops the current iteration, and hands the counts it kept aside back to the enclosing one.
     */
    void stop() {
        Iteration stopped = iteration;
        iteration = stopped.outer;
        stopped.restoreKeptStates(slotStates);
    }

    /**
     * Returns the count the tag holding {@code slot} generates its id from for the current row.
     *
     * @param owner the Facelet the slot was reserved from
     * @param slotCount the number of slots {@code owner} has reserved, covering {@code slot}
     * @param slot the slot of the tag
     * @return the count to generate the id from
     */
    int count(DefaultFacelet owner, int slotCount, int slot) {
        int[] state = slotState(owner, slotCount);
        int offset = slot * FIELDS;

        if (state[offset + EPOCH] != iteration.epoch) {
            enter(owner, state, offset);
        }

        return count(state, offset);
    }

    /**
     * Returns the count {@code base} generates its id from for the current row.
     *
     * @param base the tag id
     * @return the count to generate the id from
     */
    int count(String base) {
        return count(idStates, base);
    }

    /**
     * Returns the count the prefix of a context generates for the current row.
     *
     * @param hash the hash of the Facelet hierarchy of the context
     * @return the count to generate the prefix from
     */
    int countPrefix(Integer hash) {
        return count(prefixStates, hash);
    }

    /**
     * @return how many times the tag counted last was applied for the current row before, which is 0 for its first
     *         application
     */
    int repeat() {
        return repeat;
    }

    /**
     * @return the path of the current iteration
     */
    String path() {
        return iteration.path;
    }

    private <K> int count(KeyedCounter<K> counter, K key) {
        int[] state = counter.state(key);

        if (state[EPOCH] != iteration.epoch) {
            enter(null, state, 0);
        }

        return count(state, 0);
    }

    /**
     * Makes the state at {@code offset} count for the current iteration, first keeping the state aside when an
     * enclosing iteration still counts by it.
     *
     * @param owner the Facelet the state of a slot belongs to, or {@code null} for the state of a key
     */
    private void enter(DefaultFacelet owner, int[] state, int offset) {
        if (iteration.outer != null && iteration.outer.isOnStack(state[offset + EPOCH])) {
            iteration.keep(owner, state, offset);
        }

        state[offset + EPOCH] = iteration.epoch;
        state[offset + ROW] = NO_ROW;
    }

    private int count(int[] state, int offset) {
        if (state[offset + ROW] == iteration.row) {
            repeat = ++state[offset + REPEAT];
        } else {
            state[offset + ROW] = iteration.row;
            state[offset + REPEAT] = 0;
            repeat = 0;
        }

        return iteration.row;
    }

    private int[] slotState(DefaultFacelet owner, int slotCount) {
        int[] state = owner == cachedOwner ? cachedState : slotStates.get(owner);
        int length = slotCount * FIELDS;

        if (state == null || state.length < length) {
            state = state == null ? new int[length] : Arrays.copyOf(state, length);
            slotStates.put(owner, state);
        }

        cachedOwner = owner;
        cachedState = state;
        return state;
    }

    private static final class Iteration {

        private static final int INITIAL_CAPACITY = 4;

        private final Iteration outer;
        private final int epoch;
        private final String path;
        private int row;
        private boolean inFirstRows;

        private List<KeptState> keptStates;

        private Iteration(Iteration outer, int epoch, String key) {
            this.outer = outer;
            this.epoch = epoch;
            path = (outer == null ? "" : outer.path) + ITERATION_PATH_SEPARATOR + key;
        }

        private boolean isOnStack(int stateEpoch) {
            Iteration enclosing = this;

            while (enclosing != null && enclosing.epoch > stateEpoch) {
                enclosing = enclosing.outer;
            }

            return enclosing != null && enclosing.epoch == stateEpoch;
        }

        private void keep(DefaultFacelet owner, int[] state, int offset) {
            if (keptStates == null) {
                keptStates = new ArrayList<>(INITIAL_CAPACITY);
            }

            keptStates.add(new KeptState(owner, state, offset));
        }

        /**
         * Hands the states this iteration kept aside back to the enclosing iteration, the last kept first.
         *
         * @param slotStates the states of the slots by Facelet, which hold the current array of a slot's state
         */
        private void restoreKeptStates(Map<DefaultFacelet, int[]> slotStates) {
            if (keptStates == null) {
                return;
            }

            for (int i = keptStates.size() - 1; i >= 0; i--) {
                keptStates.get(i).restore(slotStates);
            }
        }
    }

    /**
     * The state of a tag or prefix as an enclosing iteration left it, kept aside while a nested iteration counts by it.
     */
    private static final class KeptState {

        private final DefaultFacelet owner;
        private final int[] state;
        private final int offset;
        private final int[] fields;

        private KeptState(DefaultFacelet owner, int[] state, int offset) {
            this.owner = owner;
            this.state = state;
            this.offset = offset;
            fields = Arrays.copyOfRange(state, offset, offset + FIELDS);
        }

        /**
         * Puts the kept fields back. The state of a slot is looked up anew, as its array grows when its Facelet
         * reserves more slots.
         */
        private void restore(Map<DefaultFacelet, int[]> slotStates) {
            System.arraycopy(fields, 0, owner == null ? state : slotStates.get(owner), offset, FIELDS);
        }
    }

    /**
     * The iteration state of each key.
     */
    private static final class KeyedCounter<K> {

        private final Map<K, int[]> states = new HashMap<>();

        private int[] state(K key) {
            return states.computeIfAbsent(key, k -> new int[FIELDS]);
        }
    }
}

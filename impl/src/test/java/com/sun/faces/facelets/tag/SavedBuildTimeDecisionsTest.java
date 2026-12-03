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

package com.sun.faces.facelets.tag;

import static com.sun.faces.RIConstants.BUILD_TIME_DECISIONS;
import static com.sun.faces.facelets.tag.SavedBuildTimeDecisions.sourceFingerprintKey;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.faces.config.WebConfiguration;
import com.sun.faces.config.WebConfiguration.BooleanWebContextInitParameter;
import com.sun.faces.junit.JUnitFacesTestCaseBase;

import jakarta.faces.component.UIViewRoot;

/**
 * The build which restores a view replays the decisions of the build which rendered it as long as every facelet it
 * applies had the same fingerprint then, since the key of a decision follows everything the build applied before.
 */
class SavedBuildTimeDecisionsTest extends JUnitFacesTestCaseBase {

    private static final String KEY = "1_decision";
    private static final String OTHER_KEY = "2_decision";
    private static final String PAGE = sourceFingerprintKey("/page.xhtml");
    private static final String INCLUDE = sourceFingerprintKey("/include.xhtml");
    private static final int FINGERPRINT = 1;
    private static final int EDITED_FINGERPRINT = 2;

    @BeforeEach
    @Override
    public void setUp() throws Exception {
        super.setUp();
        servletContext.removeAttribute(WebConfiguration.class.getName());
        servletContext.addInitParameter(BooleanWebContextInitParameter.RestoreBuildTimeDecisions.getQualifiedName(), "true");
    }

    @Test
    void replaysWhileEveryAppliedFaceletHasItsRenderedFingerprint() {
        startReplaying(Map.of(KEY, Boolean.TRUE, PAGE, FINGERPRINT, INCLUDE, FINGERPRINT));
        SavedBuildTimeDecisions.applyFacelet(facesContext, PAGE, FINGERPRINT);
        SavedBuildTimeDecisions.applyFacelet(facesContext, INCLUDE, FINGERPRINT);

        assertEquals(Boolean.TRUE, SavedBuildTimeDecisions.replay(facesContext, KEY));
    }

    @Test
    void stopsReplayingForTheRestOfTheBuildAtAFaceletWithAnotherFingerprint() {
        startReplaying(Map.of(KEY, Boolean.TRUE, PAGE, FINGERPRINT, INCLUDE, FINGERPRINT));
        SavedBuildTimeDecisions.applyFacelet(facesContext, PAGE, EDITED_FINGERPRINT);
        SavedBuildTimeDecisions.applyFacelet(facesContext, INCLUDE, FINGERPRINT);

        assertNull(SavedBuildTimeDecisions.replay(facesContext, KEY));
    }

    @Test
    void stopsReplayingAtAFaceletWhichWasNotAppliedWhenTheViewWasRendered() {
        startReplaying(Map.of(KEY, Boolean.TRUE, PAGE, FINGERPRINT));
        SavedBuildTimeDecisions.applyFacelet(facesContext, INCLUDE, FINGERPRINT);

        assertNull(SavedBuildTimeDecisions.replay(facesContext, KEY));
    }

    @Test
    void savesTheFingerprintsOfTheAppliedFaceletsBesideTheDecisions() {
        SavedBuildTimeDecisions.applyFacelet(facesContext, PAGE, FINGERPRINT);
        SavedBuildTimeDecisions.record(facesContext, KEY, Boolean.TRUE);

        assertEquals(Map.of(KEY, Boolean.TRUE, PAGE, FINGERPRINT), save());
    }

    @Test
    void savesNoFingerprintsWithoutDecisions() {
        SavedBuildTimeDecisions.applyFacelet(facesContext, PAGE, FINGERPRINT);

        assertEquals(Map.of(), save());
    }

    /**
     * The two builds of one postback apply other facelets when a decision changed in between, which does not change
     * their sources, so the next postback still replays.
     */
    @Test
    void replaysAfterTwoBuildsWhichAppliedOtherFaceletsOfTheSameSources() {
        SavedBuildTimeDecisions.applyFacelet(facesContext, PAGE, FINGERPRINT);
        SavedBuildTimeDecisions.applyFacelet(facesContext, PAGE, FINGERPRINT);
        SavedBuildTimeDecisions.applyFacelet(facesContext, INCLUDE, FINGERPRINT);
        SavedBuildTimeDecisions.record(facesContext, KEY, Boolean.TRUE);
        Map<String, Object> saved = save();

        startReplaying(saved);
        SavedBuildTimeDecisions.applyFacelet(facesContext, PAGE, FINGERPRINT);
        SavedBuildTimeDecisions.applyFacelet(facesContext, INCLUDE, FINGERPRINT);

        assertEquals(Boolean.TRUE, SavedBuildTimeDecisions.replay(facesContext, KEY));
    }

    /**
     * The builds of one request can apply a facelet with two fingerprints when it is edited in between, and the
     * decisions saved for it can then be of either, so the build which restores the view replays none of them.
     */
    @Test
    void stopsReplayingAtAFaceletAppliedWithTwoFingerprintsWhenTheViewWasRendered() {
        SavedBuildTimeDecisions.applyFacelet(facesContext, PAGE, FINGERPRINT);
        SavedBuildTimeDecisions.applyFacelet(facesContext, PAGE, EDITED_FINGERPRINT);
        SavedBuildTimeDecisions.record(facesContext, KEY, Boolean.TRUE);
        Map<String, Object> saved = save();

        startReplaying(saved);
        SavedBuildTimeDecisions.applyFacelet(facesContext, PAGE, EDITED_FINGERPRINT);

        assertNull(SavedBuildTimeDecisions.replay(facesContext, KEY));
    }

    /**
     * A suspended build, such as the one of the view metadata, applies a facelet which contributes nothing to the view,
     * so it neither stops the replay nor is saved.
     */
    @Test
    void ignoresAFaceletAppliedWhileSuspended() {
        startReplaying(Map.of(KEY, Boolean.TRUE, PAGE, FINGERPRINT));
        SavedBuildTimeDecisions.suspend(facesContext);
        SavedBuildTimeDecisions.applyFacelet(facesContext, INCLUDE, EDITED_FINGERPRINT);
        SavedBuildTimeDecisions.resume(facesContext);
        SavedBuildTimeDecisions.record(facesContext, KEY, Boolean.TRUE);

        assertEquals(Boolean.TRUE, SavedBuildTimeDecisions.replay(facesContext, KEY));
        assertFalse(save().containsKey(INCLUDE));
    }

    /**
     * A build of a view other than the view root, such as one built programmatically to render a mail template,
     * contributes nothing to the state of the view root, so it neither replays, stops the replay nor is saved.
     */
    @Test
    void ignoresTheBuildOfAnotherView() {
        startReplaying(Map.of(KEY, Boolean.TRUE, PAGE, FINGERPRINT));
        facesContext.setViewRoot(new UIViewRoot());
        BuildTimeDecisions previous = BuildTimeDecisions.begin(facesContext, new UIViewRoot());
        SavedBuildTimeDecisions.applyFacelet(facesContext, INCLUDE, EDITED_FINGERPRINT);
        assertNull(SavedBuildTimeDecisions.replay(facesContext, KEY));
        SavedBuildTimeDecisions.record(facesContext, OTHER_KEY, Boolean.TRUE);
        BuildTimeDecisions.end(facesContext, previous);
        SavedBuildTimeDecisions.record(facesContext, KEY, Boolean.TRUE);

        assertEquals(Boolean.TRUE, SavedBuildTimeDecisions.replay(facesContext, KEY));
        assertFalse(save().containsKey(INCLUDE));
        assertFalse(save().containsKey(OTHER_KEY));
    }

    /**
     * The tags a handler applies while it paused the replay decide for themselves, and what they decide is saved for
     * the next postback.
     */
    @Test
    void replaysNothingButRecordsWhilePaused() {
        startReplaying(Map.of(KEY, Boolean.TRUE, PAGE, FINGERPRINT));
        SavedBuildTimeDecisions.pauseReplaying(facesContext);

        assertNull(SavedBuildTimeDecisions.replay(facesContext, KEY));
        SavedBuildTimeDecisions.record(facesContext, KEY, Boolean.FALSE);
        SavedBuildTimeDecisions.resumeReplaying(facesContext);

        assertEquals(Boolean.TRUE, SavedBuildTimeDecisions.replay(facesContext, KEY));
        assertEquals(Boolean.FALSE, save().get(KEY));
    }

    /**
     * A handler which paused the replay inside the body of another one which did so as well resumes only its own pause.
     */
    @Test
    void replaysAgainOnlyAfterEveryPauseIsResumed() {
        startReplaying(Map.of(KEY, Boolean.TRUE, PAGE, FINGERPRINT));
        SavedBuildTimeDecisions.pauseReplaying(facesContext);
        SavedBuildTimeDecisions.pauseReplaying(facesContext);
        SavedBuildTimeDecisions.resumeReplaying(facesContext);

        assertNull(SavedBuildTimeDecisions.replay(facesContext, KEY));
        SavedBuildTimeDecisions.resumeReplaying(facesContext);
        assertEquals(Boolean.TRUE, SavedBuildTimeDecisions.replay(facesContext, KEY));
    }

    /**
     * A facelet applied while the replay is paused is checked as any other, so an edited one stops the replay for the
     * rest of the build.
     */
    @Test
    void stopsReplayingAtAFaceletWithAnotherFingerprintAppliedWhilePaused() {
        startReplaying(Map.of(KEY, Boolean.TRUE, PAGE, FINGERPRINT, INCLUDE, FINGERPRINT));
        SavedBuildTimeDecisions.pauseReplaying(facesContext);
        SavedBuildTimeDecisions.applyFacelet(facesContext, INCLUDE, EDITED_FINGERPRINT);
        SavedBuildTimeDecisions.resumeReplaying(facesContext);

        assertNull(SavedBuildTimeDecisions.replay(facesContext, KEY));
    }

    private void startReplaying(Map<String, Object> decisions) {
        SavedBuildTimeDecisions.startReplaying(facesContext, Map.of(BUILD_TIME_DECISIONS, decisions));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> save() {
        Map<String, Object> state = new HashMap<>();
        SavedBuildTimeDecisions.save(facesContext, state);
        return (Map<String, Object>) state.getOrDefault(BUILD_TIME_DECISIONS, Map.of());
    }
}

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
package org.eclipse.mojarra.test.restorebuildtimedecisions;

import java.io.Serializable;

import jakarta.faces.context.FacesContext;
import jakarta.faces.view.ViewScoped;
import jakarta.inject.Named;

/**
 * A view scoped bean whose {@code failing} flag makes a build time condition throw, so that a {@code c:catch} around it
 * cuts its body short in every build after the one which set the flag. It remembers in which phase the input in that
 * body was last created.
 */
@Named
@ViewScoped
public class RestoreBuildTimeDecisionsFailure implements Serializable {

    private static final long serialVersionUID = 1L;

    private boolean failing;
    private String createdIn;

    public void fail() {
        failing = true;
    }

    public void recover() {
        failing = false;
    }

    public boolean isFailing() {
        return failing;
    }

    /**
     * @return nothing, as reading it fails
     * @throws IllegalStateException always
     */
    public boolean isThrowing() {
        throw new IllegalStateException("failing");
    }

    public void created() {
        createdIn = FacesContext.getCurrentInstance().getCurrentPhaseId().getName();
    }

    public String getCreatedIn() {
        return createdIn;
    }
}

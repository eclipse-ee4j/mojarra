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

package org.eclipse.mojarra.test.spec2313;

import static jakarta.faces.component.visit.VisitContext.createVisitContext;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import jakarta.enterprise.context.RequestScoped;
import jakarta.faces.component.visit.VisitHint;
import jakarta.faces.component.visit.VisitResult;
import jakarta.faces.context.FacesContext;
import jakarta.inject.Named;

@Named
@RequestScoped
public class Spec2313 {

    public List<String> getRows() {
        return List.of("first", "second");
    }

    public String getVisitedWithoutHints() {
        return visitTable(EnumSet.noneOf(VisitHint.class));
    }

    public String getVisitedSkippingUnrendered() {
        return visitTable(EnumSet.of(VisitHint.SKIP_UNRENDERED));
    }

    public String getVisitedSkippingTransient() {
        return visitTable(EnumSet.of(VisitHint.SKIP_TRANSIENT));
    }

    private static String visitTable(Set<VisitHint> hints) {
        FacesContext context = FacesContext.getCurrentInstance();
        List<String> visitedIds = new ArrayList<>();

        context.getViewRoot().findComponent("table").visitTree(createVisitContext(context, null, hints), (visitContext, target) -> {
            visitedIds.add(target.getClientId(context));
            return VisitResult.ACCEPT;
        });

        return String.join(" ", visitedIds);
    }
}

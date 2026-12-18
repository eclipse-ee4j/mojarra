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

package org.glassfish.mojarra.flow.builder;

import java.util.List;

import jakarta.faces.flow.ViewNode;
import jakarta.faces.flow.builder.ViewBuilder;

import org.glassfish.mojarra.flow.ViewNodeImpl;

public class ViewBuilderImpl extends ViewBuilder {

    private final FlowBuilderImpl root;
    private final ViewNodeImpl viewNode;

    public ViewBuilderImpl(FlowBuilderImpl root, String viewNodeId, String vdlDocumentId) {
        this.root = root;

        List<ViewNode> viewNodes = root._getFlow()._getViews();
        viewNode = new ViewNodeImpl(viewNodeId, vdlDocumentId);
        viewNodes.add(viewNode);
    }

    @Override
    public ViewBuilder markAsStartNode() {
        root._getFlow().setStartNodeId(viewNode.getId());
        return this;
    }

}

/*
 * Copyright (c) 2023, 2026 Contributors to the Eclipse Foundation.
 * Copyright (c) 1997, 2021 Oracle and/or its affiliates. All rights reserved.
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

package org.glassfish.mojarra.renderkit;

import static org.glassfish.mojarra.util.RequestStateManager.FACES_VIEW_STATE;

import java.io.IOException;

import jakarta.faces.FacesException;
import jakarta.faces.application.StateManager.StateSavingMethod;
import jakarta.faces.context.FacesContext;
import jakarta.faces.render.ResponseStateManager;

import org.glassfish.mojarra.config.FacesContextParam;
import org.glassfish.mojarra.renderkit.RenderKitUtils.PredefinedPostbackParameter;
import org.glassfish.mojarra.util.RequestStateManager;

/**
 * <p>
 * A <code>ResonseStateManager</code> implementation for the default HTML render kit.
 */
public class ResponseStateManagerImpl extends ResponseStateManager {

    private final StateHelper helper;

    public ResponseStateManagerImpl() {
        FacesContext context = FacesContext.getCurrentInstance();
        StateSavingMethod stateSavingMethod = FacesContextParam.STATE_SAVING_METHOD.getEnum(context);
        helper = stateSavingMethod == StateSavingMethod.CLIENT ? new ClientSideStateHelper() : new ServerSideStateHelper();
    }

    // --------------------------------------- Methods from ResponseStateManager

    /**
     * @see ResponseStateManager#isPostback(jakarta.faces.context.FacesContext)
     */
    @Override
    public boolean isPostback(FacesContext context) {
        return context.getExternalContext().getRequestParameterMap().containsKey(PredefinedPostbackParameter.VIEW_STATE_PARAM.getName(context));
    }

    @Override
    public String getCryptographicallyStrongTokenFromSession(FacesContext context) {
        return helper.getCryptographicallyStrongTokenFromSession(context);
    }

    /**
     * @see ResponseStateManager#getState(jakarta.faces.context.FacesContext, java.lang.String)
     */
    @Override
    public Object getState(FacesContext context, String viewId) {
        Object state = RequestStateManager.get(context, FACES_VIEW_STATE);
        if (state == null) {
            try {
                state = helper.getState(context, viewId);
                if (state != null) {
                    RequestStateManager.set(context, FACES_VIEW_STATE, state);
                }
            }
            catch (IOException e) {
                throw new FacesException(e);
            }
        }

        return state;
    }

    /**
     * @see ResponseStateManager#writeState(jakarta.faces.context.FacesContext, java.lang.Object)
     */
    @Override
    public void writeState(FacesContext context, Object state) throws IOException {
        helper.writeState(context, state, null);
    }

    /**
     * @see ResponseStateManager#getViewState(jakarta.faces.context.FacesContext, java.lang.Object)
     */
    @Override
    public String getViewState(FacesContext context, Object state) {
        StringBuilder sb = new StringBuilder(32);
        try {
            helper.writeState(context, state, sb);
        }
        catch (IOException e) {
            throw new FacesException(e);
        }

        return sb.toString();
    }

    /**
     * @param facesContext the Faces context.
     * @param viewId the view id.
     * @return true if "stateless" was found, false otherwise.
     * @throws IllegalStateException when the request is not a postback.
     */
    @Override
    public boolean isStateless(FacesContext facesContext, String viewId) {
        return helper.isStateless(facesContext, viewId);
    }

}

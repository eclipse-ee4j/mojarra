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

package org.glassfish.mojarra.renderkit;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.glassfish.mojarra.renderkit.RenderKitUtils.PredefinedPostbackParameter.CLIENT_WINDOW_PARAM;
import static org.glassfish.mojarra.renderkit.RenderKitUtils.PredefinedPostbackParameter.RENDER_KIT_ID_PARAM;
import static org.glassfish.mojarra.renderkit.RenderKitUtils.PredefinedPostbackParameter.VIEW_STATE_PARAM;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.util.zip.Deflater;
import java.util.zip.GZIPOutputStream;

import jakarta.faces.context.FacesContext;
import jakarta.faces.context.ResponseWriter;
import jakarta.faces.lifecycle.ClientWindow;
import jakarta.faces.render.RenderKitFactory;
import jakarta.faces.render.ResponseStateManager;
import jakarta.servlet.http.HttpSession;

import org.glassfish.mojarra.RIConstants;
import org.glassfish.mojarra.config.MojarraContextParam;
import org.glassfish.mojarra.spi.SerializationProvider;
import org.glassfish.mojarra.spi.SerializationProviderFactory;
import org.glassfish.mojarra.util.ByteArrayGuardAESGCM;
import org.glassfish.mojarra.util.Util;

/**
 * Common code for the default <code>StateHelper</code> implementations.
 */
public abstract class StateHelper {

    /**
     * The compression level of a compressed view state. It compresses a serialized view state about as fast as {@link Deflater#BEST_SPEED}, to only a few
     * percent larger than the default level, which takes noticeably longer.
     */
    static final int VIEW_STATE_COMPRESSION_LEVEL = 3;

    /**
     * <p>
     * Factory for serialization streams. These are pluggable via the MojarraContextParam#SERIALIZATION_PROVIDER.
     * </p>
     */
    protected SerializationProvider serialProvider;

    /**
     * <p>
     * Flag indicating whether or not view state should be compressed to reduce the memory/bandwidth footprint. This option is common to both types of state
     * saving.
     * </p>
     */
    protected final boolean compressViewState;

    /**
     * <p>
     * The value written as the <code>autocomplete</code> attribute of the hidden fields this helper renders, which keeps password managers and browser autofill
     * away from them.
     * </p>
     */
    protected final String viewStateAutocomplete;

    // ------------------------------------------------------------ Constructors

    /**
     * Constructs a new <code>StateHelper</code> instance.
     */
    public StateHelper() {
        FacesContext ctx = FacesContext.getCurrentInstance();
        serialProvider = SerializationProviderFactory.createInstance(ctx.getExternalContext());
        compressViewState = MojarraContextParam.COMPRESS_VIEW_STATE.isEnabled(ctx);
        viewStateAutocomplete = getViewStateAutocomplete(ctx);

        if (serialProvider == null) {
            serialProvider = SerializationProviderFactory.createInstance(FacesContext.getCurrentInstance().getExternalContext());
        }
    }

    /**
     * <p>
     * Returns the value to write as the <code>autocomplete</code> attribute of the hidden fields which carry the view state.
     * </p>
     *
     * <p>
     * The deprecated <code>autoCompleteOffOnViewState</code> is honored when the replacement was not set, where <code>true</code> maps to <code>off</code> and
     * <code>false</code> to the default, which is what those two meant before the replacement existed.
     * </p>
     *
     * @return the attribute value.
     */
    static String getViewStateAutocomplete(FacesContext context) {
        if (!MojarraContextParam.VIEW_STATE_AUTOCOMPLETE.isSet(context) && MojarraContextParam.AUTO_COMPLETE_OFF_ON_VIEW_STATE.isEnabled(context)) {
            return "off";
        }

        return MojarraContextParam.VIEW_STATE_AUTOCOMPLETE.getString(context);
    }

    /**
     * Writes the <code>autocomplete</code> attribute of a hidden field carrying view state.
     *
     * @param writer the writer positioned on the open element.
     * @throws IOException when writing fails.
     */
    protected void writeViewStateAutocompleteAttribute(ResponseWriter writer) throws IOException {
        writer.writeAttribute("autocomplete", viewStateAutocomplete, null);
    }

    public static void createAndStoreCryptographicallyStrongTokenInSession(HttpSession session) {
        ByteArrayGuardAESGCM guard = new ByteArrayGuardAESGCM();
        String clearText = String.valueOf(System.currentTimeMillis());
        String result = guard.encrypt(clearText);
        result = URLEncoder.encode(result, UTF_8);
        session.setAttribute(TOKEN_NAME, result);

    }

    private static final String TOKEN_NAME = RIConstants.RI_PREFIX + "TOKEN";

    public String getCryptographicallyStrongTokenFromSession(FacesContext context) {
        String result = (String) context.getExternalContext().getSessionMap().get(TOKEN_NAME);
        if (null == result) {
            context.getExternalContext().getSession(true);
        }
        result = (String) context.getExternalContext().getSessionMap().get(TOKEN_NAME);

        return result;
    }

    // ---------------------------------------------------------- Public Methods

    /**
     * <p>
     * Functionally similar to ResponseStateManager#writeState(FacesContext, Object) with an option to write the state directly to the provided
     * <code>StringBuilder</code> without sending any markup to the client.
     * </p>
     *
     * @see ResponseStateManager#writeState(jakarta.faces.context.FacesContext, java.lang.Object)
     */
    public abstract void writeState(FacesContext ctx, Object state, StringBuilder stateCapture) throws IOException;

    /**
     * @see jakarta.faces.render.ResponseStateManager#getState(jakarta.faces.context.FacesContext, String)
     */
    public abstract Object getState(FacesContext ctx, String viewId) throws IOException;

    /**
     * @see jakarta.faces.render.ResponseStateManager#isStateless(jakarta.faces.context.FacesContext, String)
     */
    public boolean isStateless(FacesContext ctx, String viewId) throws IllegalStateException {
        if (!ctx.isPostback()) {
            throw new IllegalStateException("Cannot determine whether or not the request is stateless");
        }

        return "stateless".equals(getStateParamValue(ctx));
    }

    // ------------------------------------------------------- Protected Methods

    /**
     * @param destination the stream to write the compressed view state to
     * @param bufferSize the size of the output buffer
     * @return a stream which compresses at {@link #VIEW_STATE_COMPRESSION_LEVEL}
     * @throws IOException if the stream cannot write its header
     */
    protected static GZIPOutputStream createCompressingOutputStream(OutputStream destination, int bufferSize) throws IOException {
        return new GZIPOutputStream(destination, bufferSize) {

            {
                def.setLevel(VIEW_STATE_COMPRESSION_LEVEL);
            }

        };
    }

    /**
     * <p>
     * Get our view state from this request
     * </p>
     *
     * @param context the <code>FacesContext</code> for the current request
     *
     * @return the view state from this request
     */
    protected static String getStateParamValue(FacesContext context) {
        String pValue = VIEW_STATE_PARAM.getValue(context);
        if (pValue != null && pValue.length() == 0) {
            pValue = null;
        }

        return pValue;
    }

    /**
     * <p>
     * If a custom <code>RenderKit</code> is used, write out the ID of the <code>RenderKit</code> out as a hidden field. This will be used when restoring the
     * view state.
     * </p>
     *
     * @param context the <code>FacesContext</code> for the current request
     * @param writer the <code>ResponseWriter</code> to write to
     * @throws IOException if an error occurs writing to the client
     */
    protected void writeRenderKitIdField(FacesContext context, ResponseWriter writer) throws IOException {
        String result = context.getViewRoot().getRenderKitId();
        String defaultRkit = context.getApplication().getDefaultRenderKitId();
        if (defaultRkit == null) {
            defaultRkit = RenderKitFactory.HTML_BASIC_RENDER_KIT;
        }

        if (result != null && !defaultRkit.equals(result)) {
            writer.startElement("input", context.getViewRoot());
            writer.writeAttribute("type", "hidden", "type");
            writer.writeAttribute("name", RENDER_KIT_ID_PARAM.getName(context), "name");
            writer.writeAttribute("value", result, "value");
            writer.endElement("input");
        }

    }

    /**
     * Write the client window state field.
     *
     * @param context the Faces context.
     * @param writer the response writer.
     * @throws IOException when an I/O error occurs.
     */
    protected void writeClientWindowField(FacesContext context, ResponseWriter writer) throws IOException {
        ClientWindow window = context.getExternalContext().getClientWindow();
        if (window != null) {
            writer.startElement("input", null);
            writer.writeAttribute("type", "hidden", null);
            writer.writeAttribute("name", CLIENT_WINDOW_PARAM.getName(context), null);
            writer.writeAttribute("id", Util.getClientWindowId(context), null);
            writer.writeAttribute("value", window.getId(), null);
            writeViewStateAutocompleteAttribute(writer);
            writer.endElement("input");
        }
    }

}

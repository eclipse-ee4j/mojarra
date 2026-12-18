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

import static java.util.logging.Level.FINE;
import static java.util.logging.Level.FINEST;
import static org.glassfish.mojarra.context.SessionMap.getMutex;
import static org.glassfish.mojarra.renderkit.RenderKitUtils.PredefinedPostbackParameter.VIEW_STATE_PARAM;
import static org.glassfish.mojarra.util.Util.notNull;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InvalidClassException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import java.util.zip.GZIPInputStream;

import jakarta.faces.FacesException;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.context.ResponseWriter;

import org.glassfish.mojarra.config.FacesContextParam;
import org.glassfish.mojarra.config.MojarraContextParam;
import org.glassfish.mojarra.util.FacesLogger;
import org.glassfish.mojarra.util.LRUMap;
import org.glassfish.mojarra.util.RequestStateManager;
import org.glassfish.mojarra.util.TypedCollections;
import org.glassfish.mojarra.util.Util;

/**
 * This <code>StateHelper</code> provides the functionality associated with server-side state saving, though in actuality, it is a hybrid between client and
 * server.
 */
public class ServerSideStateHelper extends StateHelper {

    private static final Logger LOGGER = FacesLogger.APPLICATION.getLogger();

    private static final int VIEW_ID_INDEX = 0;
    private static final int SAVED_STATE_INDEX = 1;

    /**
     * Key to store the <code>AtomicInteger</code> used to generate unique state map keys.
     */
    public static final String STATEMANAGED_SERIAL_ID_KEY = ServerSideStateHelper.class.getName() + ".SerialId";

    /**
     * The top level attribute name for storing the state structures within the session. It holds one entry per stateful page, and each of those holds one entry
     * per view state of that page.
     */
    public static final String STATEFUL_PAGE_MAP = ServerSideStateHelper.class.getName() + ".StatefulPageMap";

    /**
     * The number of stateful pages retained per session, as configured by the user.
     */
    protected final Integer numberOfStatefulPages;

    /**
     * The number of view states retained per stateful page, as configured by the user.
     */
    protected final Integer numberOfViewStatesPerPage;

    /**
     * Flag determining how server state IDs are generated.
     */
    protected final boolean generateUniqueStateIds;

    /**
     * Flag determining if view state hidden input needs ID.
     */
    protected boolean enableViewStateIdRendering;

    /**
     * Flag determining whether the state is serialized before it is stored in the session.
     */
    protected final boolean serializeServerState;

    /**
     * Used to generate unique server state IDs.
     */
    protected final SecureRandom random;

    // ------------------------------------------------------------ Constructors

    /**
     * Construct a new <code>ServerSideStateHelper</code> instance.
     */
    public ServerSideStateHelper() {
        FacesContext context = FacesContext.getCurrentInstance();
        numberOfStatefulPages = MojarraContextParam.NUMBER_OF_STATEFUL_PAGES_PER_SESSION.getInt(context);
        numberOfViewStatesPerPage = MojarraContextParam.NUMBER_OF_VIEW_STATES_PER_STATEFUL_PAGE.getInt(context);
        generateUniqueStateIds = MojarraContextParam.GENERATE_UNIQUE_SERVER_STATE_IDS.isEnabled(context);
        enableViewStateIdRendering = MojarraContextParam.ENABLE_VIEW_STATE_ID_RENDERING.isEnabled(context);
        serializeServerState = FacesContextParam.SERIALIZE_SERVER_STATE.isEnabled(context);
        if (generateUniqueStateIds) {
            // Construct secure RNG.
            random = new SecureRandom();

            // Make sure SecureRandom will seed itself safely by generating a random byte. This assures that an
            // accidental invocation of setSeed will not break security.
            random.nextBytes(new byte[1]);
        }
        else {
            random = null;
        }

    }

    // ------------------------------------------------ Methods from StateHelper

    /**
     * <p>
     * Stores the provided state within the session obtained from the provided <code>FacesContext</code>
     * </p>
     *
     * <p>
     * If <code>stateCapture</code> is <code>null</code>, the composite key used to look up the actual and logical views will be written to the client as a
     * hidden field using the <code>ResponseWriter</code> from the provided <code>FacesContext</code>.
     * </p>
     *
     * <p>
     * If <code>stateCapture</code> is not <code>null</code>, the composite key will be appended to the <code>StringBuilder</code> without any markup included
     * or any content written to the client.
     */
    @Override
    @SuppressWarnings("rawtypes")
    public void writeState(FacesContext ctx, Object state, StringBuilder stateCapture) throws IOException {
        notNull("context", ctx);

        String id;

        UIViewRoot viewRoot = ctx.getViewRoot();

        if (!viewRoot.isTransient()) {
            if (!ctx.getAttributes().containsKey("org.glassfish.mojarra.ViewStateValue")) {
                notNull("state", state);
                ExternalContext externalContext = ctx.getExternalContext();
                Object sessionObj = externalContext.getSession(true);
                Map<String, Object> sessionMap = externalContext.getSessionMap();

                synchronized (getMutex(sessionObj)) {
                    Map<String, Map> pageMap = TypedCollections.dynamicallyCastMap((Map) sessionMap.get(STATEFUL_PAGE_MAP), String.class, Map.class);
                    if (pageMap == null) {
                        pageMap = Collections.synchronizedMap(new LRUMap<String, Map>(numberOfStatefulPages));
                        sessionMap.put(STATEFUL_PAGE_MAP, pageMap);
                    }

                    Object savedState = ((Map<?, ?>) state).isEmpty() ? null : handleSaveState(state);

                    String idInPageMap = (String) RequestStateManager.get(ctx, RequestStateManager.STATEFUL_PAGE_MAP);
                    if (idInPageMap == null) {
                        idInPageMap = generateUniqueStateIds ? createRandomId() : createIncrementalRequestId(ctx);
                    }
                    String idInStateMap = null;
                    if (ctx.getPartialViewContext().isPartialRequest()) {
                        // If partial request, do not change actual view Id, because page not actually changed.
                        // Otherwise partial requests will soon overflow cache with values that would be never used.
                        idInStateMap = (String) RequestStateManager.get(ctx, RequestStateManager.VIEW_STATE_MAP);
                    }
                    if (null == idInStateMap) {
                        idInStateMap = generateUniqueStateIds ? createRandomId() : createIncrementalRequestId(ctx);
                    }
                    Map<String, Object> stateMap = TypedCollections.dynamicallyCastMap(pageMap.get(idInPageMap), String.class, Object.class);
                    if (stateMap == null) {
                        stateMap = Collections.synchronizedMap(new LRUMap<>(numberOfViewStatesPerPage));
                        pageMap.put(idInPageMap, stateMap);
                    }

                    id = idInPageMap + ':' + idInStateMap;

                    stateMap.put(idInStateMap, new Object[] { viewRoot.getViewId(), savedState });

                    // always call put/setAttribute as we may be in a clustered environment.
                    sessionMap.put(STATEFUL_PAGE_MAP, pageMap);
                    ctx.getAttributes().put("org.glassfish.mojarra.ViewStateValue", id);
                }
            }
            else {
                id = (String) ctx.getAttributes().get("org.glassfish.mojarra.ViewStateValue");
            }
        }
        else {
            id = "stateless";
        }

        if (stateCapture != null) {
            stateCapture.append(id);
        }
        else {
            ResponseWriter writer = ctx.getResponseWriter();

            writer.startElement("input", null);
            writer.writeAttribute("type", "hidden", null);
            writer.writeAttribute("name", VIEW_STATE_PARAM.getName(ctx), null);
            if (enableViewStateIdRendering) {
                String viewStateId = Util.getViewStateId(ctx);
                writer.writeAttribute("id", viewStateId, null);
            }
            writer.writeAttribute("value", id, null);
            writeViewStateAutocompleteAttribute(writer);
            writer.endElement("input");

            writeClientWindowField(ctx, writer);
            writeRenderKitIdField(ctx, writer);
        }
    }

    /**
     * <p>
     * Inspects the incoming request parameters for the standardized state parameter name. In this case, the parameter value will be the composite ID generated
     * by ServerSideStateHelper#writeState(FacesContext, Object, StringBuilder).
     * </p>
     *
     * <p>
     * The composite key will be used to find the appropriate view within the session obtained from the provided <code>FacesContext</code>
     */
    @Override
    public Object getState(FacesContext ctx, String viewId) {
        String compoundId = getStateParamValue(ctx);

        if (compoundId == null) {
            return null;
        }

        if ("stateless".equals(compoundId)) {
            return "stateless";
        }

        int sep = compoundId.indexOf(':');

        if (sep == -1) {
            LOGGER.log(FINE, "Unable to restore server side state for view ID {0} as no state ID is available", viewId);
            return null;
        }

        String idInPageMap = compoundId.substring(0, sep);
        String idInStateMap = compoundId.substring(sep + 1);

        ExternalContext externalCtx = ctx.getExternalContext();
        Object sessionObj = externalCtx.getSession(false);

        // stop evaluating if the session is not available
        if (sessionObj == null) {
            LOGGER.log(FINE, "Unable to restore server side state for view ID {0} as no session is available", viewId);
            return null;
        }

        synchronized (getMutex(sessionObj)) {
            @SuppressWarnings("unchecked")
            Map<String, Map<String, Object>> pageMap = (Map<String, Map<String, Object>>) externalCtx.getSessionMap().get(STATEFUL_PAGE_MAP);
            if (pageMap != null) {
                Map<String, Object> stateMap = pageMap.get(idInPageMap);
                if (stateMap != null) {
                    RequestStateManager.set(ctx, RequestStateManager.STATEFUL_PAGE_MAP, idInPageMap);

                    Object[] entry = (Object[]) stateMap.get(idInStateMap);
                    if (entry != null && Objects.equals(entry[VIEW_ID_INDEX], viewId)) {
                        Object savedState = entry[SAVED_STATE_INDEX];
                        Object restoredState = savedState == null ? Collections.emptyMap() : restoreSavedState(savedState);
                        if (restoredState != null) {
                            RequestStateManager.set(ctx, RequestStateManager.VIEW_STATE_MAP, idInStateMap);
                        }
                        return restoredState;
                    }
                }
            }
        }

        return null;

    }

    /**
     * @param savedState the non-null state as it was stored in the session
     * @return the restored state, or <code>null</code> when it was serialized in another serialized form, which expires the view
     */
    private Object restoreSavedState(Object savedState) {
        try {
            return handleRestoreState(savedState);
        }
        catch (FacesException e) {
            if (e.getCause() instanceof InvalidClassException) {
                return null;
            }
            throw e;
        }
    }

    // ------------------------------------------------------- Protected Methods

    /**
     * @param state the object returned from <code>UIView.processSaveState</code>
     * @return If option <code>SerializeServerState</code> is <code>true</code>, serialize and return the state, otherwise, return <code>state</code> unchanged.
     */
    protected Object handleSaveState(Object state) {
        if (!serializeServerState) {
            return state;
        }

        ByteArrayOutputStream baos = new ByteArrayOutputStream(1024);
        ObjectOutputStream oas = null;
        try {
            oas = serialProvider.createObjectOutputStream(compressViewState ? createCompressingOutputStream(baos, 1024) : baos);
            oas.writeObject(state);
            oas.flush();
        }
        catch (Exception e) {
            throw new FacesException(e);
        }
        finally {
            if (oas != null) {
                try {
                    oas.close();
                }
                catch (IOException ioe) {
                    LOGGER.log(FINEST, "Closing stream", ioe);
                }
            }
        }

        return baos.toByteArray();
    }

    /**
     * @param state the state as it was stored in the session
     * @return an object that can be passed to <code>UIViewRoot.processRestoreState</code>. If option <code>SerializeServerState</code> true de-serialize the
     * state prior to returning it, otherwise return <code>state</code> as is.
     */
    protected Object handleRestoreState(Object state) {
        if (!serializeServerState) {
            return state;
        }

        try (
            ByteArrayInputStream bais = new ByteArrayInputStream((byte[]) state);
            ObjectInputStream ois = serialProvider.createObjectInputStream(inflated(bais));
        ) {
            return ois.readObject();
        }
        catch (Exception e) {
            throw new FacesException(e);
        }
    }

    /**
     * @param bais the serialized state as it was stored in the session
     * @return the given stream, inflated through a buffer when the state is compressed
     * @throws IOException if the compressed stream cannot be read
     */
    private InputStream inflated(ByteArrayInputStream bais) throws IOException {
        return compressViewState ? new BufferedInputStream(new GZIPInputStream(bais, 1024)) : bais;
    }

    /**
     * @param ctx the <code>FacesContext</code> for the current request
     * @return a unique ID for building the keys used to store views within a session
     */
    private String createIncrementalRequestId(FacesContext ctx) {
        Map<String, Object> sessionMap = ctx.getExternalContext().getSessionMap();
        AtomicInteger idgen = (AtomicInteger) sessionMap.get(STATEMANAGED_SERIAL_ID_KEY);
        if (idgen == null) {
            idgen = new AtomicInteger(1);
        }

        // always call put/setAttribute as we may be in a clustered environment.
        sessionMap.put(STATEMANAGED_SERIAL_ID_KEY, idgen);
        return UIViewRoot.UNIQUE_ID_PREFIX + idgen.getAndIncrement();

    }

    private String createRandomId() {
        return Long.valueOf(random.nextLong()).toString();
    }

}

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

// RestoreViewPhase.java

package org.glassfish.mojarra.lifecycle;

import static jakarta.faces.component.visit.VisitHint.SKIP_ITERATION;
import static jakarta.faces.event.PhaseId.RESTORE_VIEW;
import static jakarta.faces.render.ResponseStateManager.NON_POSTBACK_VIEW_TOKEN_PARAM;
import static jakarta.faces.view.ViewMetadata.hasMetadata;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.logging.Level.FINE;
import static java.util.logging.Level.SEVERE;
import static org.glassfish.mojarra.renderkit.RenderKitUtils.getResponseStateManager;
import static org.glassfish.mojarra.util.MessageUtils.NULL_CONTEXT_ERROR_MESSAGE_ID;
import static org.glassfish.mojarra.util.MessageUtils.NULL_REQUEST_VIEW_ERROR_MESSAGE_ID;
import static org.glassfish.mojarra.util.MessageUtils.RESTORE_VIEW_ERROR_MESSAGE_ID;
import static org.glassfish.mojarra.util.MessageUtils.getExceptionMessageString;
import static org.glassfish.mojarra.util.Util.getViewHandler;
import static org.glassfish.mojarra.util.Util.isOneOf;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.security.MessageDigest;
import java.util.EnumSet;
import java.util.ListIterator;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

import jakarta.el.MethodExpression;
import jakarta.faces.FacesException;
import jakarta.faces.application.ProtectedViewException;
import jakarta.faces.application.ViewExpiredException;
import jakarta.faces.application.ViewHandler;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.component.visit.VisitContext;
import jakarta.faces.component.visit.VisitHint;
import jakarta.faces.component.visit.VisitResult;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.event.AbortProcessingException;
import jakarta.faces.event.ExceptionQueuedEvent;
import jakarta.faces.event.ExceptionQueuedEventContext;
import jakarta.faces.event.PhaseEvent;
import jakarta.faces.event.PhaseId;
import jakarta.faces.event.PhaseListener;
import jakarta.faces.event.PostRestoreStateEvent;
import jakarta.faces.flow.FlowHandler;
import jakarta.faces.lifecycle.Lifecycle;
import jakarta.faces.render.ResponseStateManager;
import jakarta.faces.view.ViewDeclarationLanguage;
import jakarta.faces.view.ViewMetadata;

import org.glassfish.mojarra.application.view.ViewHandlingStrategyNotFoundException;
import org.glassfish.mojarra.application.view.ViewScopeManager;
import org.glassfish.mojarra.context.RestoredComponentResources;
import org.glassfish.mojarra.util.FacesLogger;
import org.glassfish.mojarra.util.MessageUtils;
import org.glassfish.mojarra.util.Util;

/**
 * <B>Lifetime And Scope</B>
 * <P>
 * Same lifetime and scope as DefaultLifecycleImpl.
 *
 */
public class RestoreViewPhase extends Phase {

    private static final String WEBAPP_ERROR_MESSAGE_MARKER = "jakarta.servlet.error.message"; // RequestDispatcher.ERROR_MESSAGE
    private static final String WEBAPP_ERROR_EXCEPTION_MARKER = "jakarta.servlet.error.exception"; // RequestDispatcher.ERROR_EXCEPTION

    private static final Logger LOGGER = FacesLogger.LIFECYCLE.getLogger();

    private static final int DEFAULT_HTTP_PORT = 80;
    private static final int DEFAULT_HTTPS_PORT = 443;

    private static final Set<VisitHint> SKIP_ITERATION_HINT = EnumSet.of(SKIP_ITERATION);

    // ---------------------------------------------------------- Public Methods

    @Override
    public PhaseId getId() {
        return PhaseId.RESTORE_VIEW;
    }

    @Override
    public void doPhase(FacesContext context, Lifecycle lifecycle, ListIterator<PhaseListener> listeners) {
        Util.getViewHandler(context).initView(context);
        super.doPhase(context, lifecycle, listeners);

        // Notify View Root after phase listener (if registered)
        notifyAfter(context, lifecycle);
    }

    /**
     * PRECONDITION: the necessary factories have been installed in the ServletContext attr set.
     * <P>
     *
     * POSTCONDITION: The facesContext has been initialized with a tree.
     */

    @Override
    public void execute(FacesContext facesContext) throws FacesException {
        LOGGER.fine("Entering RestoreViewPhase");
        if (facesContext == null) {
            throw new FacesException(getExceptionMessageString(NULL_CONTEXT_ERROR_MESSAGE_ID));
        }

        // If an app had explicitely set the tree in the context, use that;

        UIViewRoot viewRoot = facesContext.getViewRoot();
        if (viewRoot != null) {
            LOGGER.fine("Found a pre created view in FacesContext");
            facesContext.getViewRoot().setLocale(facesContext.getExternalContext().getRequestLocale());

            // Do per-component actions
            deliverPostRestoreStateEvent(facesContext);

            if (facesContext.isPostback()) {
                RestoredComponentResources.remember(facesContext);
            }
            else {
                facesContext.renderResponse();
            }

            return;
        }
        FacesException thrownException = null;

        try {
            // Reconstitute or create the request tree
            Map<String, Object> requestMap = facesContext.getExternalContext().getRequestMap();
            String viewId = (String) requestMap.get("jakarta.servlet.include.path_info");

            if (viewId == null) {
                viewId = facesContext.getExternalContext().getRequestPathInfo();
            }

            // It could be that this request was mapped using a prefix mapping in which case there would be no
            // path_info. Query the servlet path.
            if (viewId == null) {
                viewId = (String) requestMap.get("jakarta.servlet.include.servlet_path");
            }

            if (viewId == null) {
                viewId = facesContext.getExternalContext().getRequestServletPath();
            }

            if (viewId == null) {
                throw new FacesException(MessageUtils.getExceptionMessageString(NULL_REQUEST_VIEW_ERROR_MESSAGE_ID));
            }

            ViewHandler viewHandler = getViewHandler(facesContext);

            if (facesContext.isPostback() && !isErrorPage(facesContext)) {
                facesContext.setProcessingEvents(false);
                // try to restore the view
                viewRoot = viewHandler.restoreView(facesContext, viewId);
                if (viewRoot == null) {
                    Object[] params = { viewId };
                    throw new ViewExpiredException(getExceptionMessageString(RESTORE_VIEW_ERROR_MESSAGE_ID, params), viewId);
                }

                facesContext.setViewRoot(viewRoot);
                facesContext.setProcessingEvents(true);

                ViewScopeManager.acquireViewMap(facesContext);

                if (LOGGER.isLoggable(FINE)) {
                    LOGGER.fine("Postback: restored view for " + viewId);
                }
            }
            else {
                if (LOGGER.isLoggable(FINE)) {
                    LOGGER.fine("New request: creating a view for " + viewId);
                }

                String logicalViewId = viewHandler.deriveLogicalViewId(facesContext, viewId);
                ViewDeclarationLanguage vdl = viewHandler.getViewDeclarationLanguage(facesContext, logicalViewId);

                maybeTakeProtectedViewAction(facesContext, viewHandler, logicalViewId);

                ViewMetadata metadata = null;
                if (vdl != null) {
                    // If we have one, get the ViewMetadata...
                    metadata = vdl.getViewMetadata(facesContext, logicalViewId);

                    if (metadata != null) { // perhaps it's not supported
                        // and use it to create the ViewRoot. This will have, at most
                        // the UIViewRoot and its metadata facet.
                        viewRoot = metadata.createMetadataView(facesContext);

                        // Only skip to render response if there is no metadata
                        if (!hasMetadata(viewRoot)) {
                            facesContext.renderResponse();
                        }
                    }
                }

                if (vdl == null || metadata == null) {
                    facesContext.renderResponse();
                }

                if (viewRoot == null) {
                    viewRoot = getViewHandler(facesContext).createView(facesContext, logicalViewId);
                }
                facesContext.setViewRoot(viewRoot);
            }
        }
        catch (ViewHandlingStrategyNotFoundException e) {
            Util.sendNotFound(facesContext);
        }
        catch (Throwable fe) {
            if (fe instanceof FacesException) {
                thrownException = (FacesException) fe;
            }
            else {
                thrownException = new FacesException(fe);
            }
        }
        finally {
            if (thrownException == null) {
                if (facesContext.getViewRoot() != null) {
                    FlowHandler flowHandler = facesContext.getApplication().getFlowHandler();
                    if (flowHandler != null) {
                        flowHandler.clientWindowTransition(facesContext);
                    }

                    deliverPostRestoreStateEvent(facesContext);

                    if (facesContext.isPostback()) {
                        RestoredComponentResources.remember(facesContext);
                    }
                }
            }
            else {
                throw thrownException;
            }
        }

        LOGGER.fine("Exiting RestoreViewPhase");
    }

    void maybeTakeProtectedViewAction(FacesContext context, ViewHandler viewHandler, String viewId) {
        // http://java.net/jira/browse/JAVASERVERFACES-2204
        // PENDING: this code is optimized to be fast to write.
        // It must be optimized to be fast to run.

        // See git clone ssh://edburns@git.java.net/grizzly~git 1_9_36 for
        // how grizzly does this.

        Set<String> urlPatterns = viewHandler.getProtectedViewsUnmodifiable();

        // Implement section 12.1 of the Servlet spec (consider using Jakarta Authorization, perhaps via SPI)
        if (isProtectedView(viewId, urlPatterns)) {
            ExternalContext extContext = context.getExternalContext();
            Map<String, String> headers = extContext.getRequestHeaderMap();

            // Check the token
            ResponseStateManager rsm = getResponseStateManager(context, viewHandler.calculateRenderKitId(context));

            String incomingSecretKeyValue = extContext.getRequestParameterMap().get(NON_POSTBACK_VIEW_TOKEN_PARAM);
            if (incomingSecretKeyValue != null) {
                incomingSecretKeyValue = URLEncoder.encode(incomingSecretKeyValue, UTF_8);
            }

            String correctSecretKeyValue = rsm.getCryptographicallyStrongTokenFromSession(context);
            if (!tokensMatch(correctSecretKeyValue, incomingSecretKeyValue)) {
                LOGGER.log(SEVERE, "Protected view {0} was requested without a valid token", viewId);
                throw new ProtectedViewException();
            }

            // Check the referer header
            if (headers.containsKey("Referer")) {
                String referer = headers.get("Referer");
                boolean refererIsInProtectedSet = isProtectedView(referer, urlPatterns);
                if (!refererIsInProtectedSet) {
                    boolean refererOriginatesInThisWebapp = false;
                    try {
                        refererOriginatesInThisWebapp = refererOriginatesInWebapp(extContext, referer);
                    }
                    catch (URISyntaxException ue) {
                        throw new ProtectedViewException(ue);
                    }

                    if (!refererOriginatesInThisWebapp) {
                        String message = FacesLogger.LIFECYCLE.interpolateMessage(context, "faces.lifecycle.invalid.referer", new String[] { referer, viewId });
                        LOGGER.log(SEVERE, message);
                        throw new ProtectedViewException(message);
                    }
                }
            }

            // Check the origin header
            if (headers.containsKey("Origin")) {
                String origin = headers.get("Origin");
                boolean originIsInProtectedSet = isProtectedView(origin, urlPatterns);
                if (!originIsInProtectedSet) {
                    boolean originOriginatesInThisWebapp = false;
                    try {
                        originOriginatesInThisWebapp = originOriginatesInWebapp(extContext, origin);
                    }
                    catch (URISyntaxException ue) {
                        throw new ProtectedViewException(ue);
                    }

                    if (!originOriginatesInThisWebapp) {
                        String message = FacesLogger.LIFECYCLE.interpolateMessage(context, "faces.lifecycle.invalid.origin", new String[] { origin, viewId });
                        LOGGER.log(SEVERE, message);
                        throw new ProtectedViewException(message);
                    }
                }
            }
        }
    }

    private boolean isProtectedView(String viewToCheck, Set<String> urlPatterns) {
        boolean isProtected = false;
        for (String urlPattern : urlPatterns) {
            if (urlPattern.equals(viewToCheck)) {
                isProtected = true;
                break;
            }
        }

        return isProtected;
    }

    /**
     * Returns whether the token of the session and the token of the request are both present and equal, compared in constant time.
     */
    private static boolean tokensMatch(String sessionToken, String requestToken) {
        return sessionToken != null && requestToken != null && MessageDigest.isEqual(sessionToken.getBytes(UTF_8), requestToken.getBytes(UTF_8));
    }

    /**
     * Returns whether the given <code>Referer</code> header value points into the current web application: at the host and port of the request, and at a path
     * within its context path.
     */
    static boolean refererOriginatesInWebapp(ExternalContext extContext, String referer) throws URISyntaxException {
        URI uri = new URI(referer);

        if (!uri.isAbsolute()) {
            uri = new URI(extContext.getRequestScheme() + "://" + uriHost(extContext.getRequestServerName()) + ":" + extContext.getRequestServerPort())
                .resolve(uri);
        }

        // Normalization works on the raw path, so a parent segment can still appear once percent-encoded dots are decoded.
        String path = uri.normalize().getPath();
        String contextPath = extContext.getApplicationContextPath();
        return hostAndPortMatch(extContext, uri) && path != null && !path.contains("/../") && !path.endsWith("/..")
            && (path.equals(contextPath) || path.startsWith(contextPath + "/"));
    }

    /**
     * Returns whether the given <code>Origin</code> header value is the host and port of the request. The path of the value, if any, is ignored, and an opaque
     * origin such as <code>null</code> is never the current web application.
     */
    static boolean originOriginatesInWebapp(ExternalContext extContext, String origin) throws URISyntaxException {
        URI uri = new URI(origin);
        return uri.isAbsolute() && hostAndPortMatch(extContext, uri);
    }

    /**
     * Returns whether the given URI is at the host and port of the request. Host names are compared ignoring case. A URI without a port matches a request on
     * either default port, as a proxy which terminates TLS presents the request on another default port than the one the client used. A host which is not a
     * valid server name, such as one with an underscore, leaves the URI without a host, and is then compared as its raw authority. A URI with user info never
     * matches. An IPv6 address matches with or without its brackets.
     */
    private static boolean hostAndPortMatch(ExternalContext extContext, URI uri) {
        if (uri.getRawUserInfo() != null) {
            return false;
        }

        String serverName = extContext.getRequestServerName();
        int port = extContext.getRequestServerPort();
        boolean onDefaultPort = isOneOf(port, DEFAULT_HTTP_PORT, DEFAULT_HTTPS_PORT);

        if (uri.getHost() == null) {
            String authority = uri.getRawAuthority();
            return authority != null && (authority.equalsIgnoreCase(serverName + ":" + port) || onDefaultPort && authority.equalsIgnoreCase(serverName));
        }

        boolean portsMatch = uri.getPort() == -1 ? onDefaultPort : uri.getPort() == port;
        return bareHost(serverName).equalsIgnoreCase(bareHost(uri.getHost())) && portsMatch;
    }

    private static String bareHost(String host) {
        return host.length() > 1 && host.startsWith("[") && host.endsWith("]") ? host.substring(1, host.length() - 1) : host;
    }

    private static String uriHost(String serverName) {
        String host = bareHost(serverName);
        return host.indexOf(':') >= 0 ? "[" + host + "]" : host;
    }

    private void deliverPostRestoreStateEvent(FacesContext facesContext) throws FacesException {
        UIViewRoot root = facesContext.getViewRoot();
        PostRestoreStateEvent postRestoreStateEvent = new PostRestoreStateEvent(root);
        try {
            facesContext.getApplication().publishEvent(facesContext, PostRestoreStateEvent.class, root);
            VisitContext visitContext = VisitContext.createVisitContext(facesContext, null, SKIP_ITERATION_HINT);
            root.visitTree(visitContext, (context, target) -> {
                postRestoreStateEvent.setComponent(target);
                target.processEvent(postRestoreStateEvent);
                return VisitResult.ACCEPT;
            });
        }
        catch (AbortProcessingException e) {
            facesContext.getApplication()
                .publishEvent(
                    facesContext, ExceptionQueuedEvent.class,
                    new ExceptionQueuedEventContext(facesContext, e, null, PhaseId.RESTORE_VIEW)
                );
        }
    }

    // --------------------------------------------------------- Private Methods

    /**
     * Notify afterPhase listener that is registered on the View Root.
     *
     * @param context the FacesContext for the current request
     * @param lifecycle lifecycle instance
     */
    private void notifyAfter(FacesContext context, Lifecycle lifecycle) {
        UIViewRoot viewRoot = context.getViewRoot();
        if (viewRoot == null) {
            return;
        }

        MethodExpression afterPhase = viewRoot.getAfterPhaseListener();
        if (afterPhase != null) {
            try {
                PhaseEvent event = new PhaseEvent(context, RESTORE_VIEW, lifecycle);
                afterPhase.invoke(context.getELContext(), new Object[] { event });
            }
            catch (Exception e) {
                if (LOGGER.isLoggable(SEVERE)) {
                    LOGGER.log(
                        SEVERE, "severe.component.unable_to_process_expression",
                        new Object[] { afterPhase.getExpressionString(), "afterPhase" }
                    );
                }
                return;
            }
        }
    }

    /**
     * The Servlet specification states that if an error occurs in the application and there is a matching error-page declaration, the that original request the
     * cause the error is forwarded to the error page.
     *
     * If the error occurred during a post-back and a matching error-page definition was found, then an attempt to restore the error view would be made as the
     * jakarta.faces.ViewState marker would still be in the request parameters.
     *
     * Use this method to determine if the current request is an error page to avoid the above condition.
     *
     * @param context the FacesContext for the current request
     * @return <code>true</code> if <code>WEBAPP_ERROR_MESSAGE_MARKER</code> or <code>WEBAPP_ERROR_EXCEPTION_MARKER</code> is found in the request, otherwise
     * return <code>false</code>
     */
    private static boolean isErrorPage(FacesContext context) {
        Map<String, Object> requestMap = context.getExternalContext().getRequestMap();
        return requestMap.get(WEBAPP_ERROR_MESSAGE_MARKER) != null || requestMap.get(WEBAPP_ERROR_EXCEPTION_MARKER) != null;
    }

}

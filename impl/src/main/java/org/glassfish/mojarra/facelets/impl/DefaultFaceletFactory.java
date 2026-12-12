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

package org.glassfish.mojarra.facelets.impl;

import static java.util.logging.Level.FINEST;
import static java.util.regex.Pattern.quote;
import static org.glassfish.mojarra.RIConstants.CHAR_ENCODING;
import static org.glassfish.mojarra.cdi.CdiUtils.getViewFacelet;
import static org.glassfish.mojarra.util.Util.getCdiBeanManager;
import static org.glassfish.mojarra.util.Util.isEmpty;
import static org.glassfish.mojarra.util.Util.notNull;
import static org.glassfish.mojarra.util.Util.saveDOCTYPEToFacesContextAttributes;
import static org.glassfish.mojarra.util.Util.saveXMLDECLToFacesContextAttributes;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.UnsupportedEncodingException;
import java.net.MalformedURLException;
import java.net.URL;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

import jakarta.el.ELException;
import jakarta.faces.FacesException;
import jakarta.faces.FactoryFinder;
import jakarta.faces.application.Application;
import jakarta.faces.component.Doctype;
import jakarta.faces.component.UIComponent;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.view.facelets.Facelet;
import jakarta.faces.view.facelets.FaceletCache;
import jakarta.faces.view.facelets.FaceletCacheFactory;
import jakarta.faces.view.facelets.FaceletException;
import jakarta.faces.view.facelets.FaceletHandler;

import org.glassfish.mojarra.RIConstants;
import org.glassfish.mojarra.application.ApplicationAssociate;
import org.glassfish.mojarra.application.resource.ResourceLibraryContracts;
import org.glassfish.mojarra.application.resource.ResourceManager;
import org.glassfish.mojarra.config.MojarraContextParam;
import org.glassfish.mojarra.context.FacesFileNotFoundException;
import org.glassfish.mojarra.facelets.compiler.Compiler;
import org.glassfish.mojarra.util.Cache;
import org.glassfish.mojarra.util.FacesLogger;
import org.glassfish.mojarra.util.Util;

/**
 * Default FaceletFactory implementation.
 *
 * @author Jacob Hookom
 */
public class DefaultFaceletFactory {

    protected final static Logger log = FacesLogger.FACELETS_FACTORY.getLogger();

    private static final String ARCHIVE_PROTOCOL = "jar";
    private static final String ARCHIVE_SEPARATOR = "!/";
    private static final String RESOURCE_LIBRARY_DIR = "/META-INF/resources/";
    private static final String CONTRACTS_DIR = "/" + ResourceLibraryContracts.META_INF_CONTRACTS_DIR + "/";
    private static final String FLOWS_DIR = "/" + RIConstants.FLOW_IN_JAR_PREFIX + "/";
    private static final String RELATIVE_PATH_REQUIRED = " must be a relative path within the application";

    private Compiler compiler;

    // We continue to use a ResourceResolver just in case someone
    // provides a custom one. The DefaultResourceResolver simply uses
    // the ResourceHandler to do its work.
    private DefaultResourceResolver resolver;
    private ResourceManager manager;
    private URL baseUrl;
    private String baseUrlAsString;
    private String realPathUrlAsString;
    private String[] faceletResourceSuffixes;
    private long refreshPeriodInMillis;
    private FaceletCache<DefaultFacelet> cache;
    private ConcurrentMap<String, FaceletCache<DefaultFacelet>> cachePerContract;

    Cache<String, IdMapper> idMappers;

    private final AtomicLong fabricatedFaceletCount = new AtomicLong();

    // ------------------------------------------------------------ Constructors

    public DefaultFaceletFactory() {
        refreshPeriodInMillis = -1;
    }

    @SuppressWarnings({ "rawtypes", "unchecked" })
    public final void init(
        FacesContext facesContext, Compiler compiler, DefaultResourceResolver resolver, final long refreshPeriodInSeconds, FaceletCache cache
    )
    {
        notNull("compiler", compiler);
        notNull("resolver", resolver);

        this.compiler = compiler;
        cachePerContract = new ConcurrentHashMap<>();
        this.manager = ApplicationAssociate.getInstance(facesContext.getExternalContext()).getResourceManager();
        initResourceResolution(resolver, Util.getFaceletResourceSuffixes(facesContext), facesContext.getExternalContext().getRealPath("/"));
        this.idMappers = MojarraContextParam.USE_FACELETS_ID.isEnabled(facesContext) ? null : new Cache<>(new IdMapperFactory());
        this.refreshPeriodInMillis = refreshPeriodInSeconds >= 0 ? refreshPeriodInSeconds * 1000 : -1;
        if (log.isLoggable(Level.FINE)) {
            log.log(Level.FINE, "Using ResourceResolver: {0}", resolver);
            log.log(Level.FINE, "Using Refresh Period ms: {0}", refreshPeriodInMillis);
        }

        // We can cast to the FaceletCache<DefaultFacelet> here because we know
        // that the Generics information is only used at compile time, and all cache
        // implementations will be using instance factories provided by us and returning DefaultFacelet
        this.cache = initCache(cache);
    }

    /**
     * Installs everything {@link #resolveURL(URL, String)} needs to resolve a path and to decide whether the result is a Facelet of this application.
     *
     * <p>
     * The webapp root is known by two urls. The first is the one the resolver returns for {@code /}. The second is the file url of the real path of {@code /},
     * for a container that returns a url of another scheme for a directory than for a file within it, such as GlassFish returning {@code jndi:} for the former
     * and {@code file:} for the latter.
     *
     * @param resolver the resolver to look webapp relative paths up with.
     * @param faceletResourceSuffixes the suffixes a Facelet resource may have.
     * @param realPath the real path of the webapp root, or null if the webapp is not exploded on disk.
     */
    void initResourceResolution(DefaultResourceResolver resolver, String[] faceletResourceSuffixes, String realPath) {
        this.resolver = resolver;
        this.faceletResourceSuffixes = faceletResourceSuffixes;
        baseUrl = resolver.resolveUrl("/");
        baseUrlAsString = withTrailingSlash(baseUrl.toExternalForm());
        realPathUrlAsString = realPath == null ? null : toDirectoryUrl(realPath);
    }

    /**
     * Returns the file url of the given directory in the form {@link File#toURI()} gives it, with the path made canonical, as a container serving a file out of
     * that directory does. Returns null if the path cannot be made canonical, which leaves the resolver url the only webapp root.
     */
    private static String toDirectoryUrl(String realPath) {
        try {
            return withTrailingSlash(new File(realPath).getCanonicalFile().toURI().toURL().toExternalForm());
        }
        catch (IOException e) {
            log.log(Level.FINE, e, () -> "Cannot express real path " + realPath + " as a webapp root url");
            return null;
        }
    }

    private static String withTrailingSlash(String url) {
        return url.endsWith("/") ? url : url + '/';
    }

    public DefaultResourceResolver getResourceResolver() {
        return resolver;
    }

    public Facelet getMetadataFacelet(FacesContext context, String viewId) throws IOException {
        Facelet facelet = getViewFacelet(getCdiBeanManager(context), viewId);
        if (facelet == null) {
            facelet = getMetadataFacelet(context, resolveURL(viewId));
        }

        return facelet;
    }

    public Facelet getFacelet(FacesContext context, String viewId) throws IOException {
        Facelet facelet = getViewFacelet(getCdiBeanManager(context), viewId);
        if (facelet == null) {
            facelet = getFacelet(context, resolveURL(viewId));
        }

        return facelet;
    }

    /**
     * Resolves a path based on the passed URL. If the path starts with '/', then resolve the path against
     * {@link jakarta.faces.context.ExternalContext#getResource(java.lang.String) jakarta.faces.context.ExternalContext#getResource(java.lang.String)}.
     * Otherwise create a new URL via {@link URL#URL(java.net.URL, java.lang.String) URL(URL, String)} from the path without its query string and fragment, and
     * with every run of slashes collapsed into one.
     *
     * @param source base to resolve from
     * @param path relative path to the source
     *
     * @return resolved URL
     *
     * @throws IOException when an I/O exception occurs
     */
    public URL resolveURL(URL source, String path) throws IOException {
        requirePlainRelativePath(path);

        // PENDING(FCAPUTO): always go to the resolver to make resource library contracts work with relative urls
        if (path.startsWith("/")) {
            URL url = this.resolver.resolveUrl(path);
            if (url == null) {
                throw new FacesFileNotFoundException(path + " Not Found in ExternalContext as a Resource");
            }
            // A top-level view is already constrained by the ViewHandler/container; an include or
            // template (resolved against a nested facelet as source) must point at a Facelet resource,
            // so a user-controlled src cannot disclose descriptors such as /WEB-INF/web.xml.
            if (source != baseUrl) {
                requireFaceletResource(url, path);
            }
            return url;
        }

        // A relative src/template must resolve to a Facelet inside this application. Reject absolute
        // URLs (http:, file:, jar:, ...) whose scheme discards the base, "../" traversal that escapes
        // the deployment, and any non-Facelet resource.
        URL url = new URL(source, toCanonicalRelativePath(path));
        requireSameOrigin(source, url, path);
        requireWithinApplicationRoot(source, url, path);
        requireFaceletResource(url, path);
        return url;
    }

    /**
     * Rejects a path that is not plain: one holding a percent sign or a backslash. A path is authored in the facelet, so it is already decoded and slash
     * delimited; either character is one a downstream decoder or a file system turns into a separator after {@link URL#URL(URL, String)} kept it literal and
     * the containment check accepted it, which lets it traverse when the resource is read. A path holding either character is therefore unsupported, even where
     * the character legitimately appears in a resource name.
     *
     * @param path path as declared by the Facelet.
     * @throws FacesFileNotFoundException if the path holds a percent sign or a backslash.
     */
    private static void requirePlainRelativePath(String path) throws FacesFileNotFoundException {
        if (path.indexOf('%') >= 0 || path.indexOf('\\') >= 0) {
            throw new FacesFileNotFoundException(path + RELATIVE_PATH_REQUIRED);
        }
    }

    /**
     * Returns the given relative path without its query string and fragment, and with every run of slashes collapsed into one. A Facelet is a file, so neither
     * carries meaning in a path to one. The resolved url is the key the Facelet is cached under, so each spelling of a path to the same file must resolve to
     * the same url.
     *
     * @param path relative path as declared by the Facelet.
     * @return the canonical relative path.
     * @throws FacesFileNotFoundException if nothing remains of the path.
     */
    private static String toCanonicalRelativePath(String path) throws FacesFileNotFoundException {
        if (!path.isEmpty() && path.indexOf('?') < 0 && path.indexOf('#') < 0 && !path.contains("//")) {
            return path;
        }

        StringBuilder canonical = new StringBuilder(path.length());

        for (int i = 0; i < path.length(); i++) {
            char c = path.charAt(i);

            if (c == '?' || c == '#') {
                break;
            }

            if (c != '/' || canonical.length() == 0 || canonical.charAt(canonical.length() - 1) != '/') {
                canonical.append(c);
            }
        }

        if (canonical.length() == 0) {
            throw new FacesFileNotFoundException(path + RELATIVE_PATH_REQUIRED);
        }

        return canonical.toString();
    }

    private void requireSameOrigin(URL source, URL url, String path) throws FacesFileNotFoundException {
        if (!url.getProtocol().equals(source.getProtocol()) || !Objects.equals(getOrigin(url), getOrigin(source))) {
            throw new FacesFileNotFoundException(path + RELATIVE_PATH_REQUIRED);
        }
    }

    /**
     * A container serves its Facelets from a union of resource roots: the webapp itself, any further resource base it was configured with, and every
     * {@code META-INF/resources} on the classpath. A resolved url is within the application when it lands in the webapp, or in the resource root of the Facelet
     * declaring the path, so that a Facelet which a resource library contributes may resolve a relative path within that library whether the library is
     * deployed as an archive or exploded on disk.
     *
     * @param source url of the Facelet declaring the path.
     * @param url url the path resolved to.
     * @param path path as declared by that Facelet.
     * @throws FacesFileNotFoundException if the resolved url lies in neither.
     */
    private void requireWithinApplicationRoot(URL source, URL url, String path) throws FacesFileNotFoundException {
        String urlAsString = url.toExternalForm();

        if (getWebappPath(urlAsString) == null && !urlAsString.startsWith(getResourceRoot(source.toExternalForm()))) {
            throw new FacesFileNotFoundException(path + " is not within the application root");
        }
    }

    /**
     * Returns the resource root the given Facelet comes out of: the resource library directory it lives under, else the contract or flow directory it lives
     * under, else its own directory. The root must be a pure function of the url. Anything request scoped, such as the locale or the active resource library
     * contracts, would let the request order decide how far a relative path may reach.
     * <p>
     * The markers below are the complete set of directories this implementation serves Facelets out of. A further one has to be added here, or Facelets under
     * it are bounded by their own directory.
     *
     * @param source external form of the Facelet url to return the resource root of.
     * @return the resource root, as a url prefix ending in a slash.
     */
    private static String getResourceRoot(String source) {
        int library = source.lastIndexOf(RESOURCE_LIBRARY_DIR);

        if (library >= 0) {
            return source.substring(0, library + RESOURCE_LIBRARY_DIR.length());
        }

        String contract = getNamedRoot(source, CONTRACTS_DIR);

        if (contract != null) {
            return contract;
        }

        String flow = getNamedRoot(source, FLOWS_DIR);

        if (flow != null) {
            return flow;
        }

        int directory = source.lastIndexOf('/');

        return directory < 0 ? source + '/' : source.substring(0, directory + 1);
    }

    /**
     * Returns the root of a directory whose contents are one level of named subdirectories, such as the contracts and the flows directory: the root is the
     * named subdirectory the Facelet lives in, not the directory holding them all, so that one contract or flow cannot reach into another.
     *
     * @param source external form of the Facelet url to return the resource root of.
     * @param marker the directory holding the named subdirectories, slash delimited on both ends.
     * @return the resource root, as a url prefix ending in a slash, or null if the Facelet does not live under one.
     */
    private static String getNamedRoot(String source, String marker) {
        int start = source.lastIndexOf(marker);

        if (start < 0) {
            return null;
        }

        int end = source.indexOf('/', start + marker.length());

        return end < 0 ? null : source.substring(0, end + 1);
    }

    /**
     * A nested scheme carries no authority: every {@code jar:} URL has a null one, so a remote archive would compare equal to the local archive holding the
     * facelet. The archive a resource lives in is therefore its origin.
     *
     * @return the origin to compare a resolved URL against the facelet it was resolved from.
     */
    private static String getOrigin(URL url) {
        if (!ARCHIVE_PROTOCOL.equals(url.getProtocol())) {
            return url.getAuthority();
        }

        String form = url.toExternalForm();
        int separator = form.indexOf(ARCHIVE_SEPARATOR);

        return separator == -1 ? form : form.substring(0, separator + ARCHIVE_SEPARATOR.length());
    }

    private void requireFaceletResource(URL url, String path) throws FacesFileNotFoundException {
        String resourcePath = url.getPath();
        for (String suffix : faceletResourceSuffixes) {
            if (resourcePath.endsWith(suffix)) {
                return;
            }
        }
        throw new FacesFileNotFoundException(path + " is not a Facelet resource");
    }

    /**
     * Returns true if the facelet at the given source url may not access the given path because it points into the resource library contracts directory. A
     * contract's own facelets may reference each other; any facelet outside the contracts directory may not reach into it.
     * <p>
     * The path is evaluated as it is declared rather than as it resolves: a template which a contract supplies resolves to a location inside that contract,
     * which is legitimate and must not be denied. An absolute path is therefore taken as-is, because resolving it against the source url would discard the
     * webapp base and hide the contracts directory from the check.
     *
     * @param src url of the facelet declaring the path.
     * @param relativePath path as declared by that facelet.
     * @return true if that facelet may not access that path.
     * @throws IOException if the path cannot be resolved against the source url.
     */
    public boolean isContractsResourceAccessDenied(URL src, String relativePath) throws IOException {
        String targetPath = relativePath.startsWith("/") ? relativePath : getWebappPath(new URL(src, toCanonicalRelativePath(relativePath)));

        if (targetPath == null || !manager.isContractsResource(targetPath)) {
            return false;
        }

        String sourcePath = getWebappPath(src);
        return sourcePath == null || !manager.isContractsResource(sourcePath);
    }

    /**
     * Returns the given url as a path relative to the webapp root, or null if it does not reside in the webapp.
     *
     * @param url url to express relative to the webapp root.
     * @return the webapp relative path, or null.
     */
    private String getWebappPath(URL url) {
        return getWebappPath(url.toExternalForm());
    }

    private String getWebappPath(String urlAsString) {
        String webappPath = stripRoot(urlAsString, baseUrlAsString);
        return webappPath != null ? webappPath : stripRoot(urlAsString, realPathUrlAsString);
    }

    private static String stripRoot(String urlAsString, String root) {
        return root != null && urlAsString.startsWith(root) ? urlAsString.substring(root.length()) : null;
    }

    /**
     * Create a Facelet from the passed URL. This method checks if the cached Facelet needs to be refreshed before returning. If so, uses the passed URL to
     * build a new instance;
     *
     * @param context the involved faces context
     * @param url source url
     *
     * @return Facelet instance
     *
     * @throws IOException when an I/O exception occurs
     * @throws FaceletException when a Facelet exception occurs
     * @throws FacesException when a Faces exception occurs
     * @throws ELException when an EL exception occurs
     */
    public Facelet getFacelet(FacesContext context, URL url) throws IOException {
        Facelet result = getCache(context).getFacelet(url);

        DefaultFacelet _facelet = null;
        if (result instanceof DefaultFacelet) {
            _facelet = (DefaultFacelet) result;

            Doctype doctype = _facelet.getSavedDoctype();
            if (doctype != null) {
                saveDOCTYPEToFacesContextAttributes(doctype);
            }

            String xmlDecl = _facelet.getSavedXMLDecl();
            if (xmlDecl != null) {
                saveXMLDECLToFacesContextAttributes(xmlDecl);
            }
        }

        return result;
    }

    public Facelet getMetadataFacelet(FacesContext context, URL url) throws IOException {
        return getCache(context).getViewMetadataFacelet(url);
    }

    /**
     * @return false when every facelet cache in use is the default one with refreshing disabled. Then a compiled facelet is never replaced.
     */
    public boolean canRefresh() {
        return canRefresh(cache, cachePerContract == null ? Collections.emptyList() : cachePerContract.values());
    }

    /**
     * @param cache the facelet cache of the application.
     * @param contractCaches the facelet caches of the resource library contracts in use.
     * @return true unless every given cache is the default one with refreshing disabled.
     */
    static boolean canRefresh(FaceletCache<DefaultFacelet> cache, Collection<FaceletCache<DefaultFacelet>> contractCaches) {
        if (!neverExpires(cache)) {
            return true;
        }
        for (FaceletCache<DefaultFacelet> contractCache : contractCaches) {
            if (!neverExpires(contractCache)) {
                return true;
            }
        }
        return false;
    }

    private static boolean neverExpires(FaceletCache<DefaultFacelet> faceletCache) {
        return faceletCache instanceof DefaultFaceletCache && ((DefaultFaceletCache) faceletCache).neverExpires();
    }

    public boolean needsToBeRefreshed(URL url) {
        if (!cache.isFaceletCached(url)) {
            return true;
        }
        if (cachePerContract == null) {
            return false;
        }

        // PENDING(FCAPUTO) not sure, if this is what we want.
        for (FaceletCache<DefaultFacelet> faceletCache : cachePerContract.values()) {
            if (!faceletCache.isFaceletCached(url)) {
                return true;
            }
        }

        return false;
    }

    public UIComponent _createComponent(FacesContext context, String taglibURI, String tagName, Map<String, Object> attributes) {
        // PENDING(FCAPUTO) does this work for resource library contracts? I think so.
        UIComponent result = null;
        Application app = context.getApplication();
        ExternalContext extContext = context.getExternalContext();
        File tmpDir = (File) extContext.getApplicationMap().get("jakarta.servlet.context.tempdir");
        File tempFile = null;
        OutputStreamWriter osw = null;
        try {

            // create a temporary file in that directory
            tempFile = File.createTempFile("mojarra", ".tmp", tmpDir);
            osw = new OutputStreamWriter(new FileOutputStream(tempFile), RIConstants.CHAR_ENCODING);
            osw.append("<?xml version='1.0' encoding='");
            osw.append(RIConstants.CHAR_ENCODING);
            osw.append("' ?>");
            osw.append("<!DOCTYPE html PUBLIC \"-//W3C//DTD XHTML 1.0 Transitional//EN\" \"http://www.w3.org/TR/xhtml1/DTD/xhtml1-transitional.dtd\">");
            osw.append("<html xmlns=\"http://www.w3.org/1999/xhtml\"\n");
            osw.append("      xmlns:j=\"").append(taglibURI).append("\">");
            osw.append("  <j:").append(tagName).append(" ");

            if (!isEmpty(attributes)) {
                for (Map.Entry<String, Object> attr : attributes.entrySet()) {
                    osw.append(attr.getKey()).append("=\"").append(attr.getValue().toString()).append("\"").append(" ");
                }
            }

            String tempId = context.getViewRoot().createUniqueId(context, tagName);
            osw.append(" id=\"").append(tempId).append("\" />");
            osw.append("</html>");
            try {
                osw.flush();
                osw.close();
            }
            catch (IOException ex) {
                if (log.isLoggable(FINEST)) {
                    log.log(FINEST, "Flushing and closing stream", ex);
                }
            }

            URL fabricatedFaceletPage = tempFile.toURI().toURL();
            Facelet fabricatedFacelet = createFabricatedFacelet(fabricatedFaceletPage);
            UIComponent tmp = app.createComponent("jakarta.faces.NamingContainer");
            tmp.setId(context.getViewRoot().createUniqueId());
            fabricatedFacelet.apply(context, tmp);
            result = tmp.findComponent(tempId);
            tmp.getChildren().clear();
            osw = null;

        }
        catch (MalformedURLException mue) {
            log.log(FINEST, "Invalid URL", mue);
        }
        catch (IOException ioe) {
            log.log(FINEST, "I/O error", ioe);
        }
        finally {
            if (osw != null) {
                try {
                    osw.close();
                }
                catch (IOException ioe) {
                    log.log(FINEST, "Closing stream", ioe);
                }
            }

            if (tempFile != null) {
                boolean successful = tempFile.delete();
                if (!successful && log.isLoggable(FINEST)) {
                    log.log(FINEST, "Unable to delete temporary file.");
                }
            }
        }

        try {
            byte[] faceletPage = "facelet".getBytes(CHAR_ENCODING);
            new ByteArrayInputStream(faceletPage);
        }
        catch (UnsupportedEncodingException uee) {
            if (log.isLoggable(Level.SEVERE)) {
                log.log(Level.SEVERE, "Unsupported encoding when creating component for " + tagName + " in " + taglibURI, uee);
            }
        }

        if (result != null) {
            result.setId(null);
        }

        return result;
    }

    // ---------------------------------------------------------- Private Methods

    @SuppressWarnings("unchecked")
    private FaceletCache<DefaultFacelet> initCache(FaceletCache<DefaultFacelet> cache) {
        if (cache == null) {
            FaceletCacheFactory cacheFactory = (FaceletCacheFactory) FactoryFinder.getFactory(FactoryFinder.FACELET_CACHE_FACTORY);
            cache = cacheFactory.getFaceletCache();
        }

        // Create instance factories for the cache, so that the cache can
        // create Facelets and Metadata Facelets
        FaceletCache.MemberFactory<DefaultFacelet> faceletFactory = key -> createFacelet(key);
        FaceletCache.MemberFactory<DefaultFacelet> metadataFaceletFactory = key -> createMetadataFacelet(key);

        cache.setCacheFactories(faceletFactory, metadataFaceletFactory);
        return cache;
    }

    private FaceletCache<DefaultFacelet> getCache(FacesContext context) {
        List<String> contracts = context.getResourceLibraryContracts();
        if (!contracts.isEmpty()) {
            StringBuilder builder = new StringBuilder();
            for (int i = 0; i < contracts.size(); i++) {
                builder.append(contracts.get(i));
                if (i + 1 != contracts.size()) {
                    builder.append(",");
                }
            }

            String contractsKey = builder.toString();
            FaceletCache<DefaultFacelet> faceletCache = cachePerContract.get(contractsKey);
            if (faceletCache == null) {
                // PENDING(FCAPUTO) we don't support org.glassfish.mojarra.context.MojarraContextParam#FaceletCache for
                // contracts
                faceletCache = initCache(null);
                cachePerContract.putIfAbsent(contractsKey, faceletCache);
                faceletCache = cachePerContract.get(contractsKey);
            }

            return faceletCache;
        }

        return cache;
    }

    private URL resolveURL(String uri) throws IOException {
        // PENDING(FCAPUTO) Deactivated caching for resource library contracts. If we still want to cache it, we need a cache
        // per contract libraries list.
        // But the ResourceHandler caches on his own (using ResourceManager).
        URL url = resolveURL(baseUrl, uri);
        if (url == null) {
            throw new IOException("'" + uri + "' not found.");
        }

        return url;
    }

    /**
     * Uses the internal Compiler reference to build a Facelet given the passed URL.
     *
     * @param url source
     *
     * @return a Facelet instance
     *
     * @throws IOException
     * @throws FaceletException
     * @throws FacesException
     * @throws ELException
     */
    private DefaultFacelet createFacelet(URL url) throws IOException {
        return createFacelet(url, null, false);
    }

    /**
     * Creates the Facelet for the one-shot page {@link #_createComponent} fabricates. Every such page lives in its own temporary file, so its alias is a key
     * the application scoped {@link #idMappers} cache would never see again: it gets its own mapper instead.
     */
    DefaultFacelet createFabricatedFacelet(URL url) throws IOException {
        return createFacelet(url, createFabricatedIdMapper(), true);
    }

    /**
     * Returns the {@link IdMapper} a fabricated Facelet installs for its own build, numbered so that its ids stay apart from those of every other mapper, or
     * null when this application does not alias ids at all.
     */
    IdMapper createFabricatedIdMapper() {
        return idMappers == null ? null : IdMapper.numbered(fabricatedFaceletCount.incrementAndGet());
    }

    private DefaultFacelet createFacelet(URL url, IdMapper ownIdMapper, boolean fabricated) throws IOException {
        if (log.isLoggable(Level.FINE)) {
            log.fine("Creating Facelet for: " + url);
        }
        String alias = getAlias(url);
        try {
            FaceletHandler h = compiler.compile(url, alias);
            return new DefaultFacelet(this, compiler.createExpressionFactory(), url, alias, h, ownIdMapper, fabricated);
        }
        catch (FileNotFoundException fnfe) {
            throw new FileNotFoundException("Facelet " + alias + " not found at: " + url.toExternalForm());
        }
    }

    String getAlias(URL url) {
        String webappPath = getWebappPath(url);
        return '/' + (webappPath != null ? webappPath : url.getFile().replaceFirst(quote(baseUrl.getFile()), ""));
    }

    private DefaultFacelet createMetadataFacelet(URL url) throws IOException {
        log.fine(() -> "Creating Metadata Facelet for: " + url);

        String alias = getAlias(url);
        try {
            return new DefaultFacelet(
                this,
                compiler.createExpressionFactory(),
                url, alias,
                compiler.metadataCompile(url, alias)
            );
        }
        catch (FileNotFoundException fnfe) {
            throw new FileNotFoundException("Facelet " + alias + " not found at: " + url.toExternalForm());
        }

    }

    public long getRefreshPeriodInMillis() {
        return refreshPeriodInMillis;
    }

    // ---------------------------------------------------------- Nested Classes

    private static final class IdMapperFactory implements Cache.Factory<String, IdMapper> {

        // ------------------------------------------ Methods from Cache.Factory

        @Override
        public IdMapper newInstance(String arg) throws InterruptedException {
            return new IdMapper();
        }

    }

}

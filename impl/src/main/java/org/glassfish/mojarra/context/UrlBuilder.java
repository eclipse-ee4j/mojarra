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

package org.glassfish.mojarra.context;

import static java.util.Collections.emptyList;
import static org.glassfish.mojarra.RIConstants.CHAR_ENCODING;

import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.faces.context.FacesContext;
import jakarta.faces.lifecycle.ClientWindow;
import jakarta.faces.render.ResponseStateManager;

import org.glassfish.mojarra.util.Util;

/**
 * <p>
 * The <strong>UrlBuilder</strong> provides a convenient way to assemble a URL. It follows the standard Builder Pattern. A seed URL is provided, which is broken
 * into parts to allow for dynamic assembly. When the URL is to be build, a call to createUrl() assembles the parts into a relative URL. This class should be
 * extended if the developer wishes to have it deal with absolute URLs.
 * </p>
 *
 * <p>
 * Note that this class is optimized to parse the query string lazily so as to avoid unnecessary work if the seed URL differs little from the URL to be built.
 * </p>
 */
class UrlBuilder {

    public static final char QUERY_STRING_SEPARATOR = '?';
    public static final char PARAMETER_PAIR_SEPARATOR = '&';
    public static final char PARAMETER_NAME_VALUE_SEPARATOR = '=';
    public static final char FRAGMENT_SEPARATOR = '#';

    private final StringBuilder url;
    private String path;
    private String queryString;
    private String fragment;
    private Map<String, List<String>> parameters;
    private final Charset encoding;

    // ------------------------------------------------------------ Constructors

    public UrlBuilder(String url, String encoding) {
        if (Util.trimToNull(url) == null) {
            throw new IllegalArgumentException("Url cannot be empty");
        }
        this.url = new StringBuilder(url.length() * 2);
        extractSegments(url);
        this.encoding = encoding != null ? Charset.forName(encoding) : null;
        // PERF TL lookup per-instance
    }

    public UrlBuilder(String url) {
        this(url, CHAR_ENCODING);
    }

    // ---------------------------------------------------------- Public Methods

    public UrlBuilder addParameters(String name, List<String> values) {
        name = Util.trimToNull(name);
        if (name == null) {
            throw new IllegalArgumentException("Parameter name cannot be empty");
        }
        addValuesToParameter(encode(name), values, true);

        return this;
    }

    public UrlBuilder addParameters(Map<String, List<String>> params) {
        if (params != null && !params.isEmpty()) {
            for (Map.Entry<String, List<String>> entry : params.entrySet()) {
                String paramName = Util.trimToNull(entry.getKey());
                if (paramName == null) {
                    throw new IllegalArgumentException("Parameter name cannot be empty");
                }
                addValuesToParameter(encode(paramName), entry.getValue(), true);
            }
        }

        return this;
    }

    public UrlBuilder setPath(String path) {
        if (Util.trimToNull(path) == null) {
            throw new IllegalArgumentException("Path cannot be empty");
        }
        this.path = path;
        return this;
    }

    /**
     * Setting a query string consecutively will replace all but the last one. Otherwise, the name/value pairs in the query string contribute to the parameters
     * already established.
     */
    public UrlBuilder setQueryString(String queryString) {
        this.queryString = queryString;
        cleanQueryString();
        return this;
    }

    /**
     * The fragment is appended at the end of the url after a hash mark. It represents the fragment of the document that should be brought into focus when the
     * document is rendered. Setting the fragment replaces the previous value.
     */
    public UrlBuilder setFragment(String fragment) {
        this.fragment = fragment;
        cleanFragment();
        return this;
    }

    public String createUrl() {
        appendPath();
        appendQueryString();
        appendFragment();
        return url.toString();
    }

    // ------------------------------------------------------- Protected Methods

    protected String getPath() {
        return path;
    }

    protected Map<String, List<String>> getParameters() {
        parseQueryString();
        return parameters;
    }

    protected void parseQueryString() {
        if (parameters == null) {
            parameters = new LinkedHashMap<>();
        }

        // if query string is null, then it has been parsed into parameters
        if (queryString == null) {
            return;
        }

        String[] pairs = Util.split(queryString, PARAMETER_PAIR_SEPARATOR);
        for (String pair : pairs) {
            String[] nameAndValue = Util.split(pair, PARAMETER_NAME_VALUE_SEPARATOR);
            // ignore malformed pair
            if (nameAndValue.length != 2 || Util.trimToNull(nameAndValue[0]) == null) {
                continue;
            }

            addValueToParameter(nameAndValue[0], nameAndValue[1], false);
        }

        queryString = null;
    }

    protected void appendPath() {
        url.append(path);
    }

    protected void appendQueryString() {
        char nextSeparatorChar = QUERY_STRING_SEPARATOR;

        if (queryString != null) {
            url.append(QUERY_STRING_SEPARATOR).append(queryString);
            nextSeparatorChar = PARAMETER_PAIR_SEPARATOR;
        }

        if (parameters != null) {
            for (Map.Entry<String, List<String>> param : parameters.entrySet()) {
                for (String value : param.getValue()) {
                    url.append(nextSeparatorChar);
                    url.append(param.getKey());
                    url.append(PARAMETER_NAME_VALUE_SEPARATOR);
                    url.append(value);
                    nextSeparatorChar = PARAMETER_PAIR_SEPARATOR;
                }
            }
        }

        boolean hasQueryString = nextSeparatorChar == PARAMETER_PAIR_SEPARATOR;
        appendClientWindow(FacesContext.getCurrentInstance(), url, hasQueryString, encoding);
    }

    protected void appendFragment() {
        if (fragment != null) {
            url.append(FRAGMENT_SEPARATOR).append(fragment);
        }
    }

    protected void extractSegments(String url) {
        int fragmentIndex = url.indexOf(FRAGMENT_SEPARATOR);
        if (fragmentIndex != -1) {
            fragment = url.substring(fragmentIndex + 1);
            cleanFragment();
            url = url.substring(0, fragmentIndex);
        }

        int queryStringIndex = url.indexOf(QUERY_STRING_SEPARATOR);
        if (queryStringIndex != -1) {
            queryString = url.substring(queryStringIndex + 1);
            cleanQueryString();
            path = url.substring(0, queryStringIndex);
        }
        else {
            path = url;
        }
    }

    protected void addValueToParameter(String name, String value, boolean replace) {
        List<String> values = value == null ? emptyList() : List.of(value);
        addValuesToParameter(name, values, replace);
    }

    protected void addValuesToParameter(String name, List<String> valuesRef, boolean replace) {
        List<String> values = new ArrayList<>(valuesRef != null ? valuesRef.size() : 0);
        if (valuesRef != null) {
            for (String string : valuesRef) {
                if (string != null) {
                    values.add(encode(string));
                }
            }
        }

        if (parameters == null) {
            parameters = new LinkedHashMap<>();
        }

        if (replace) {
            parameters.put(name, values);
        }
        else {
            List<String> oldValues = parameters.get(name);
            if (oldValues != null) {
                oldValues.addAll(values);
                values = oldValues;
            }
            parameters.put(name, values);
        }
    }

    // ---------------------------------------------------------- Package Methods

    /**
     * Appends the client window id and the additional query parameters of the client window to the given URL, if client window rendering is enabled and the URL
     * does not contain the client window id yet.
     *
     * @param context The involved faces context.
     * @param url The URL to append to.
     * @param hasQueryString Whether the URL already has a query string.
     * @param encoding The character encoding to URL-encode with, or {@code null} for UTF-8.
     */
    static void appendClientWindow(FacesContext context, StringBuilder url, boolean hasQueryString, Charset encoding) {
        ClientWindow cw = context.getExternalContext().getClientWindow();
        if (cw == null || !cw.isClientWindowRenderModeEnabled(context) || hasQueryParameter(url, ResponseStateManager.CLIENT_WINDOW_URL_PARAM)) {
            return;
        }

        Charset charset = encoding != null ? encoding : StandardCharsets.UTF_8;
        url.append(hasQueryString ? PARAMETER_PAIR_SEPARATOR : QUERY_STRING_SEPARATOR);
        appendParameter(url, ResponseStateManager.CLIENT_WINDOW_URL_PARAM, cw.getId(), charset);

        Map<String, String> additionalParams = cw.getQueryURLParameters(context);
        if (additionalParams != null) {
            for (Map.Entry<String, String> param : additionalParams.entrySet()) {
                url.append(PARAMETER_PAIR_SEPARATOR);
                appendParameter(url, param.getKey(), param.getValue(), charset);
            }
        }
    }

    private static boolean hasQueryParameter(StringBuilder url, String name) {
        int query = url.indexOf(String.valueOf(QUERY_STRING_SEPARATOR));
        if (query == -1) {
            return false;
        }

        int fragment = url.indexOf(String.valueOf(FRAGMENT_SEPARATOR), query);
        int end = fragment == -1 ? url.length() : fragment;
        String key = name + PARAMETER_NAME_VALUE_SEPARATOR;
        for (int i = url.indexOf(key, query); i != -1 && i < end; i = url.indexOf(key, i + 1)) {
            char previous = url.charAt(i - 1);
            if (previous == QUERY_STRING_SEPARATOR || previous == PARAMETER_PAIR_SEPARATOR) {
                return true;
            }
        }

        return false;
    }

    // --------------------------------------------------------- Private Methods

    private String encode(String string) {
        return encoding != null ? URLEncoder.encode(string, encoding) : string;
    }

    private static void appendParameter(StringBuilder url, String name, String value, Charset charset) {
        url.append(URLEncoder.encode(name, charset)).append(PARAMETER_NAME_VALUE_SEPARATOR).append(URLEncoder.encode(String.valueOf(value), charset));
    }

    private void cleanFragment() {
        if (fragment != null) {
            String f = fragment.trim();
            if (!f.isEmpty() && f.charAt(0) == FRAGMENT_SEPARATOR) {
                f = f.substring(1);
            }
            fragment = f.isEmpty() ? null : f;
        }
    }

    private void cleanQueryString() {
        if (queryString != null) {
            String q = queryString.trim();
            if (!q.isEmpty() && q.charAt(0) == QUERY_STRING_SEPARATOR) {
                q = q.substring(1);
            }
            queryString = q.isEmpty() ? null : q;
        }
    }

}

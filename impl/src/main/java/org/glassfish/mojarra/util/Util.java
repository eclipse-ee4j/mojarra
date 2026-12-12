/*
 * Copyright (c) 2021, 2026 Contributors to the Eclipse Foundation.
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

// Util.java

package org.glassfish.mojarra.util;

import static jakarta.faces.application.ViewHandler.CHARACTER_ENCODING_KEY;
import static jakarta.servlet.http.HttpServletResponse.SC_NOT_FOUND;
import static java.lang.Character.isDigit;
import static java.util.Arrays.asList;
import static java.util.Collections.emptyList;
import static java.util.logging.Level.FINE;
import static java.util.logging.Level.FINEST;
import static java.util.logging.Level.SEVERE;
import static org.glassfish.mojarra.RIConstants.CDI_BEAN_MANAGER;
import static org.glassfish.mojarra.RIConstants.EMPTY_STRING;
import static org.glassfish.mojarra.RIConstants.FACELETS_ENCODING_DYNAMIC_KEY;
import static org.glassfish.mojarra.RIConstants.FACELETS_ENCODING_KEY;
import static org.glassfish.mojarra.RIConstants.FACES_SERVLET_MAPPINGS;
import static org.glassfish.mojarra.RIConstants.FACES_SERVLET_REGISTRATION;
import static org.glassfish.mojarra.util.MessageUtils.ILLEGAL_ATTEMPT_SETTING_APPLICATION_ARTIFACT_ID;
import static org.glassfish.mojarra.util.MessageUtils.NAMED_OBJECT_NOT_FOUND_ERROR_MESSAGE_ID;
import static org.glassfish.mojarra.util.MessageUtils.NULL_PARAMETERS_ERROR_MESSAGE_ID;
import static org.glassfish.mojarra.util.MessageUtils.NULL_VIEW_ID_ERROR_MESSAGE_ID;
import static org.glassfish.mojarra.util.MessageUtils.getExceptionMessageString;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.JarURLConnection;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLConnection;
import java.net.URLDecoder;
import java.nio.channels.ClosedChannelException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Enumeration;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.Spliterator;
import java.util.Spliterators;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import javax.naming.InitialContext;
import javax.naming.NamingException;
import javax.xml.XMLConstants;
import javax.xml.namespace.NamespaceContext;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;
import javax.xml.transform.TransformerFactory;
import javax.xml.validation.SchemaFactory;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathExpressionException;
import javax.xml.xpath.XPathFactory;

import jakarta.el.ValueExpression;
import jakarta.enterprise.inject.spi.BeanManager;
import jakarta.enterprise.inject.spi.CDI;
import jakarta.enterprise.inject.spi.el.ELAwareBeanManager;
import jakarta.faces.FacesException;
import jakarta.faces.application.Application;
import jakarta.faces.application.StateManager;
import jakarta.faces.application.ViewHandler;
import jakarta.faces.component.Doctype;
import jakarta.faces.component.NamingContainer;
import jakarta.faces.component.UIComponent;
import jakarta.faces.component.UINamingContainer;
import jakarta.faces.component.UIViewRoot;
import jakarta.faces.component.search.UntargetableComponent;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.faces.convert.Converter;
import jakarta.faces.event.AbortProcessingException;
import jakarta.faces.render.ResponseStateManager;
import jakarta.faces.webapp.FacesServlet;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletRegistration;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletMapping;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.MappingMatch;

import org.glassfish.mojarra.RIConstants;
import org.glassfish.mojarra.application.ApplicationAssociate;
import org.glassfish.mojarra.config.FacesContextParam;
import org.glassfish.mojarra.config.manager.FacesSchema;
import org.glassfish.mojarra.io.FastStringWriter;

/**
 * <B>Util</B> is a class ...
 *
 * <B>Lifetime And Scope</B>
 *
 */
public class Util {

    // Log instance for this class
    private static final Logger LOGGER = FacesLogger.APPLICATION.getLogger();

    // README - make sure to add the message identifier constant
    // (ex: Util.CONVERSION_ERROR_MESSAGE_ID) and the number of substitution
    // parameters to test/org/glassfish/mojarra/util/TestUtil_messages (see comment there).

    /**
     * Flag that, when true, enables special behavior in Mojarra to enable unit testing.
     */
    private static boolean unitTestModeEnabled = false;

    private static final String FACES_SERVLET_CLASS = FacesServlet.class.getName();

    private Util() {
        throw new IllegalStateException();
    }

    private static Collection<String> getFacesServletMappings(ServletContext servletContext) {
        // check servlet context during initialization to avoid ConfigureListener to call the servlet registration
        @SuppressWarnings("unchecked")
        Collection<String> mappings = (Collection<String>) servletContext.getAttribute(FACES_SERVLET_MAPPINGS);
        if (mappings != null) {
            return mappings;
        }

        ServletRegistration facesRegistration = getExistingFacesServletRegistration(servletContext);

        if (facesRegistration != null) {
            return facesRegistration.getMappings();
        }

        return emptyList();
    }

    public static ServletRegistration getExistingFacesServletRegistration(ServletContext servletContext) {
        Map<String, ? extends ServletRegistration> existing = servletContext.getServletRegistrations();
        for (ServletRegistration registration : existing.values()) {
            if (FACES_SERVLET_CLASS.equals(registration.getClassName())) {
                return registration;
            }
        }

        return null;
    }

    public static Optional<ServletRegistration> getFacesServletRegistration(FacesContext context) {
        Object unKnownContext = context.getExternalContext().getContext();
        if (unKnownContext instanceof ServletContext) {
            return Optional.ofNullable((ServletRegistration) ((ServletContext) unKnownContext).getAttribute(FACES_SERVLET_REGISTRATION));
        }

        return Optional.empty();
    }

    /**
     * <p>
     * Convenience method for determining if the request associated with the specified <code>FacesContext</code> is a PortletRequest submitted by the JSR-301
     * bridge.
     * </p>
     *
     * @param context the <code>FacesContext</code> associated with the request.
     */
    public static boolean isPortletRequest(FacesContext context) {
        return context.getExternalContext().getRequestMap().get("javax.portlet.faces.phase") != null;
    }

    public static String generateCreatedBy(FacesContext facesContext) {
        String applicationContextPath = "unitTest";
        try {
            applicationContextPath = facesContext.getExternalContext().getApplicationContextPath();
        }
        catch (Throwable e) {
            // ignore
        }

        return applicationContextPath + " " + Thread.currentThread() + " " + System.currentTimeMillis();

    }

    /**
     * <p>
     * Factory method for creating the various Faces listener instances that may be referenced by <code>type</code> or <code>binding</code>.
     * </p>
     * <p>
     * If <code>binding</code> is not <code>null</code> and the evaluation result is not <code>null</code> return that instance. Otherwise try to instantiate an
     * instances based on <code>type</code>.
     * </p>
     *
     * @param type the <code>Listener</code> type
     * @param binding a <code>ValueExpression</code> which resolves to a <code>Listener</code> instance
     * @return a <code>Listener</code> instance based off the provided <code>type</code> and <code>binding</code>
     */
    public static Object getListenerInstance(ValueExpression type, ValueExpression binding) {
        FacesContext faces = FacesContext.getCurrentInstance();
        Object instance = null;
        if (faces == null) {
            return null;
        }

        if (binding != null) {
            instance = binding.getValue(faces.getELContext());
        }
        if (instance == null && type != null) {
            try {
                instance = ReflectionUtils.newInstance(type.getValue(faces.getELContext()));
            }
            catch (IllegalArgumentException | ReflectiveOperationException | SecurityException e) {
                throw new AbortProcessingException(e.getMessage(), e);
            }

            if (binding != null) {
                binding.setValue(faces.getELContext(), instance);
            }
        }

        return instance;
    }

    public static void setUnitTestModeEnabled(boolean enabled) {
        unitTestModeEnabled = enabled;
    }

    public static boolean isUnitTestModeEnabled() {
        return unitTestModeEnabled;
    }

    public static interface ThrowingBiConsumer<T, U> {

        void accept(T t, U u) throws Exception;

    }

    private static <F> void setFeature(ThrowingBiConsumer<F, Boolean> setter, F feature, Boolean flag) {
        try {
            setter.accept(feature, flag);
        }
        catch (Exception e) {
            throw new IllegalArgumentException("The feature '" + feature + "' is not supported by your XML processor.", e);
        }
    }

    private static <F> void setPossiblyUnsupportedFeature(ThrowingBiConsumer<F, Boolean> setter, F feature, Boolean flag) {
        try {
            setFeature(setter, feature, flag);
        }
        catch (IllegalArgumentException e) {
            LOGGER.log(Level.FINE, e.getMessage(), e);
        }
    }

    public static TransformerFactory createTransformerFactory() {
        ClassLoader cl = Thread.currentThread().getContextClassLoader();
        TransformerFactory factory;
        try {
            Thread.currentThread().setContextClassLoader(Util.class.getClassLoader());
            factory = TransformerFactory.newInstance();
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, EMPTY_STRING);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, EMPTY_STRING);
            setFeature(factory::setFeature, XMLConstants.FEATURE_SECURE_PROCESSING, true);
        }
        finally {
            Thread.currentThread().setContextClassLoader(cl);
        }
        return factory;
    }

    public static SAXParserFactory createSAXParserFactory() {
        ClassLoader cl = Thread.currentThread().getContextClassLoader();
        SAXParserFactory factory;
        try {
            Thread.currentThread().setContextClassLoader(Util.class.getClassLoader());
            factory = SAXParserFactory.newInstance();
        }
        finally {
            Thread.currentThread().setContextClassLoader(cl);
        }
        return factory;
    }

    public static DocumentBuilderFactory createDocumentBuilderFactory() {
        ClassLoader cl = Thread.currentThread().getContextClassLoader();
        DocumentBuilderFactory factory;
        try {
            Thread.currentThread().setContextClassLoader(Util.class.getClassLoader());
            factory = createLocalDocumentBuilderFactory();
        }
        finally {
            Thread.currentThread().setContextClassLoader(cl);
        }
        return factory;
    }

    public static DocumentBuilderFactory createLocalDocumentBuilderFactory() {
        DocumentBuilderFactory factory;
        factory = DocumentBuilderFactory.newInstance();
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        setFeature(factory::setFeature, XMLConstants.FEATURE_SECURE_PROCESSING, true);
        setPossiblyUnsupportedFeature(factory::setFeature, "http://xml.org/sax/features/external-general-entities", false);
        setPossiblyUnsupportedFeature(factory::setFeature, "http://xml.org/sax/features/external-parameter-entities", false);
        setPossiblyUnsupportedFeature(factory::setFeature, "http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        return factory;
    }

    public static SchemaFactory createSchemaFactory(String uri) {
        ClassLoader cl = Thread.currentThread().getContextClassLoader();
        SchemaFactory factory;
        try {
            Thread.currentThread().setContextClassLoader(Util.class.getClassLoader());
            factory = SchemaFactory.newInstance(uri);
        }
        finally {
            Thread.currentThread().setContextClassLoader(cl);
        }
        return factory;
    }

    public static final Map<String, Class<?>> primitiveTypes = Map.of(
        "byte", byte.class,
        "short", short.class,
        "int", int.class,
        "long", long.class,
        "float", float.class,
        "double", double.class,
        "boolean", boolean.class,
        "char", char.class
    );

    @SuppressWarnings("unchecked")
    public static <T> Class<T> loadClass(String name, Object fallbackClass) throws ClassNotFoundException {
        // Primitive Type
        Class<?> primitiveType = primitiveTypes.get(name);
        if (primitiveType != null)
            return (Class<T>) primitiveType;

        // Class.forName
        ClassLoader loader = getCurrentLoader(fallbackClass);
        return (Class<T>) Class.forName(name, true, loader);
    }

    @SuppressWarnings("unchecked")
    public static <T> Class<T> loadClass2(String name, Object fallbackClass) {
        try {
            ClassLoader loader = Thread.currentThread().getContextClassLoader();
            if (loader == null) {
                loader = fallbackClass.getClass().getClassLoader();
            }

            return (Class<T>) Class.forName(name, true, loader);
        }
        catch (ClassNotFoundException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    public static <T> T newInstance(Class<T> clazz) {
        try {
            return clazz.getDeclaredConstructor().newInstance();
        }
        catch (IllegalArgumentException | ReflectiveOperationException | SecurityException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
    }

    public static ClassLoader getCurrentLoader(Object fallbackClass) {
        ClassLoader loader = getContextClassLoader();
        if (loader == null) {
            loader = fallbackClass.getClass().getClassLoader();
        }
        return loader;
    }

    private static ClassLoader getContextClassLoader() {
        return Thread.currentThread().getContextClassLoader();
    }

    /**
     * <p>
     * Whether JNDI can be reached from this application, which it cannot on every platform: Google App Engine forbids <code>javax.naming</code> outright. Asked
     * per call rather than remembered, because the answer belongs to the class loader of the application and this class may be shared between several.
     * </p>
     *
     * @return whether JNDI is available.
     */
    public static boolean isJndiAvailable() {
        ClassLoader loader = getContextClassLoader();

        if (loader == null) {
            loader = Util.class.getClassLoader();
        }

        try {
            loader.loadClass("javax.naming.InitialContext");
            return true;
        }
        catch (Exception e) {
            LOGGER.log(Level.FINE, "javax.naming is unavailable.", e);
            return false;
        }
    }

    /**
     * <p>
     * Identify and return the class loader that is associated with the calling web application.
     * </p>
     *
     * @throws FacesException if the web application class loader cannot be identified
     */
    public static ClassLoader getContextClassLoader2() throws FacesException {
        // J2EE 1.3 (and later) containers are required to make the
        // web application class loader visible through the context
        // class loader of the current thread.
        ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
        if (classLoader == null) {
            throw new FacesException("getContextClassLoader");
        }

        return classLoader;
    }

    public static String removeAllButLastSlashPathSegment(String input) {
        // Trim the leading lastSlash, if any.
        if (input.charAt(0) == '/') {
            input = input.substring(1);
        }
        int len = input.length();
        // Trim the trailing lastSlash, if any.
        if (input.charAt(len - 1) == '/') {
            input = input.substring(0, len - 1);
        }

        // Trim any path segments that remain, leaving only the
        // last path segment.
        int slash = input.lastIndexOf("/");

        // Do we have a "/"?
        if (-1 != slash) {
            input = input.substring(slash + 1);
        }

        return input;
    }

    /**
     * @return the filename extension or null. the method is null-safe
     */
    public static String fileExtension(String filename) {
        final String notBlankFilename = nullIfBlank(filename);
        if (notBlankFilename == null)
            return null;
        int idx = notBlankFilename.lastIndexOf('.');
        return idx == -1 ? null : notBlankFilename.substring(idx + 1);
    }

    public static String removeAllButNextToLastSlashPathSegment(String input) {
        // Trim the leading lastSlash, if any.
        if (input.charAt(0) == '/') {
            input = input.substring(1);
        }
        int len = input.length();
        // Trim the trailing lastSlash, if any.
        if (input.charAt(len - 1) == '/') {
            input = input.substring(0, len - 1);
        }

        // Trim any path segments that remain, leaving only the
        // last path segment.
        int lastSlash = input.lastIndexOf("/");

        // Do we have a "/"?
        if (-1 != lastSlash) {

            int startOrPreviousSlash = input.lastIndexOf("/", lastSlash - 1);
            startOrPreviousSlash = -1 == startOrPreviousSlash ? 0 : startOrPreviousSlash;

            input = input.substring(startOrPreviousSlash, lastSlash);
        }

        return input;
    }

    public static String removeLastPathSegment(String input) {
        int slash = input.lastIndexOf("/");

        // Do we have a "/"?
        if (-1 != slash) {
            input = input.substring(0, slash);
        }

        return input;
    }

    public static void notNegative(String varname, long number) {
        if (number < 0) {
            throw new IllegalArgumentException("\"" + varname + "\" is negative");
        }
    }

    public static void notNull(String varname, Object var) {
        if (var == null) {
            throw new NullPointerException(getExceptionMessageString(NULL_PARAMETERS_ERROR_MESSAGE_ID, varname));
        }
    }

    public static void notNullViewId(String viewId) {
        if (viewId == null) {
            throw new IllegalArgumentException(getExceptionMessageString(NULL_VIEW_ID_ERROR_MESSAGE_ID));
        }
    }

    public static void notNullNamedObject(Object object, String objectId, String logMsg) {
        if (object == null) {
            Object[] params = { objectId };
            if (LOGGER.isLoggable(SEVERE)) {
                LOGGER.log(SEVERE, logMsg, params);
            }

            throw new FacesException(getExceptionMessageString(NAMED_OBJECT_NOT_FOUND_ERROR_MESSAGE_ID, params));
        }
    }

    public static void canSetAppArtifact(ApplicationAssociate applicationAssociate, String artifactName) {
        if (applicationAssociate.hasRequestBeenServiced()) {
            throw new IllegalStateException(getExceptionMessageString(ILLEGAL_ATTEMPT_SETTING_APPLICATION_ARTIFACT_ID, artifactName));
        }
    }

    public static void notNullAttribute(String attributeName, Object attribute) {
        if (attribute == null) {
            throw new FacesException("The \"" + attributeName + "\" attribute is required");
        }
    }

    public static ValueExpression getValueExpressionNullSafe(UIComponent component, String name) {
        ValueExpression valueExpression = component.getValueExpression(name);

        notNullAttribute(name, valueExpression);

        return valueExpression;
    }

    /**
     * Returns true if the given string is null or is empty.
     *
     * @param string The string to be checked on emptiness.
     * @return True if the given string is null or is empty.
     */
    public static boolean isEmpty(String string) {
        return string == null || string.isEmpty();
    }

    /**
     * Returns true if the given string is null or is blank.
     *
     * @param string The string to be checked.
     * @return True if the given string is null or is blank.
     */
    public static boolean isBlank(String string) {
        return string == null || string.isBlank();
    }

    /**
     * @return null if the passed String is null or blank, s otherwise
     */
    public static String nullIfBlank(String s) {
        return isBlank(s) ? null : s;
    }

    /**
     * Returns the given string without any leading and trailing character which {@link String#trim()} or {@link String#strip()} would remove, or null if
     * nothing is left. Neither of those two covers the other: trim removes every character up to and including U+0020, strip removes every
     * {@link Character#isWhitespace(char)} character, and only their union leaves a string which is safe to write out unencoded.
     *
     * @param string The string to be trimmed.
     * @return The trimmed string, or null if it is null or if nothing is left after trimming.
     */
    public static String trimToNull(String string) {
        if (string == null) {
            return null;
        }

        int start = 0;
        int end = string.length();

        while (start < end && isTrimmable(string.charAt(start))) {
            start++;
        }

        while (end > start && isTrimmable(string.charAt(end - 1))) {
            end--;
        }

        return start == end ? null : string.substring(start, end);
    }

    private static boolean isTrimmable(char character) {
        return character <= ' ' || Character.isWhitespace(character);
    }

    /**
     * Returns <code>true</code> if the given array is null or is empty.
     *
     * @param array The array to be checked on emptiness.
     * @return <code>true</code> if the given array is null or is empty.
     */
    public static boolean isEmpty(Object[] array) {
        return array == null || array.length == 0;
    }

    /**
     * Returns <code>true</code> if the given collection is null or is empty.
     *
     * @param collection The collection to be checked on emptiness.
     * @return <code>true</code> if the given collection is null or is empty.
     */
    public static boolean isEmpty(Collection<?> collection) {
        return collection == null || collection.isEmpty();
    }

    public static boolean isNotEmpty(Collection<?> collection) {
        return !isEmpty(collection);
    }

    /**
     * Returns <code>true</code> if the given value is null or is empty. Types of String, Collection, Map, Optional and Array are recognized. If none is
     * recognized, then examine the emptiness of the toString() representation instead.
     *
     * @param value The value to be checked on emptiness.
     * @return <code>true</code> if the given value is null or is empty.
     */
    public static boolean isEmpty(Object value) {
        if (value == null) {
            return true;
        }
        else if (value instanceof String) {
            return ((String) value).isEmpty();
        }
        else if (value instanceof Collection<?>) {
            return ((Collection<?>) value).isEmpty();
        }
        else if (value instanceof Map<?, ?>) {
            return ((Map<?, ?>) value).isEmpty();
        }
        else if (value instanceof Optional<?>) {
            return ((Optional<?>) value).isEmpty();
        }
        else if (value.getClass().isArray()) {
            return Array.getLength(value) == 0;
        }
        else {
            return value.toString() == null || value.toString().isEmpty();
        }
    }

    /**
     * Returns true if all values are empty, false if at least one value is not empty.
     *
     * @param values the values to be checked on emptiness
     * @return True if all values are empty, false otherwise
     */
    public static boolean isAllEmpty(Object... values) {
        for (Object value : values) {
            if (!isEmpty(value)) {
                return false;
            }
        }

        return true;
    }

    /**
     * Returns <code>true</code> if at least one value is empty.
     *
     * @param values the values to be checked on emptiness
     * @return <code>true</code> if any value is empty and <code>false</code> if no values are empty
     */
    public static boolean isAnyEmpty(Object... values) {
        for (Object value : values) {
            if (isEmpty(value)) {
                return true;
            }
        }

        return false;
    }

    public static boolean isAllNull(Object... values) {
        for (Object value : values) {
            if (value != null) {
                return false;
            }
        }

        return true;
    }

    public static boolean isAnyNull(Object... values) {
        for (Object value : values) {
            if (value == null) {
                return true;
            }
        }

        return false;
    }

    /**
     * Returns <code>true</code> if the given object equals one of the given objects.
     *
     * @param <T> The generic object type.
     * @param object The object to be checked if it equals one of the given objects.
     * @param objects The argument list of objects to be tested for equality.
     * @return <code>true</code> if the given object equals one of the given objects.
     */
    @SafeVarargs
    public static <T> boolean isOneOf(T object, T... objects) {
        for (Object other : objects) {
            if (Objects.equals(object, other)) {
                return true;
            }
        }

        return false;
    }

    /**
     * Returns the first argument if is non-null, otherwise the second argument.
     *
     * @param <T> The generic object type.
     * @param o1 The value to be tested for to be tested for non-<code>null</code>.
     * @param o2 The alternative value to be returned if value is null
     * @return value if is not null, otherwise return alternative
     */
    public static <T> T coalesce(T o1, T o2) {
        return o1 != null ? o1 : o2;
    }

    /**
     * Returns the first non-<code>null</code> object of the argument list, or <code>null</code> if there is no such element.
     *
     * @param <T> The generic object type.
     * @param objects The argument list of objects to be tested for non-<code>null</code>.
     * @return The first non-<code>null</code> object of the argument list, or <code>null</code> if there is no such element.
     */
    @SafeVarargs
    public static <T> T coalesce(T... objects) {
        for (T object : objects) {
            if (object != null) {
                return object;
            }
        }

        return null;
    }

    public static <T> List<T> reverse(List<T> list) {
        int length = list.size();
        List<T> result = new ArrayList<>(length);

        for (int i = length - 1; i >= 0; i--) {
            result.add(list.get(i));
        }

        return result;
    }

    /**
     * Returns <code>true</code> if the given string starts with one of the given prefixes.
     *
     * @param string The object to be checked if it starts with one of the given prefixes.
     * @param prefixes The argument list of prefixes to be checked
     *
     * @return <code>true</code> if the given string starts with one of the given prefixes.
     */
    public static boolean startsWithOneOf(String string, String... prefixes) {
        if (prefixes == null) {
            return false;
        }

        for (String prefix : prefixes) {
            if (string.startsWith(prefix)) {
                return true;
            }
        }

        return false;
    }

    // Collections --------------------------------------------------------------------------------

    /**
     * Ported from Java 19+
     *
     * @param numMappings number of expected elements to be stored in the Map
     * @return the correct initial capacity for a {@link Map} to contain numMappings elements without rehashing
     */
    public static int calculateMapCapacity(int numMappings) {
        return (int) Math.ceil(numMappings / 0.75);
    }

    // Locale --------------------------------------------------------------------------------

    /**
     * @param context the <code>FacesContext</code> for the current request
     * @return the Locale from the UIViewRoot, the the value of Locale.getDefault()
     */
    public static Locale getLocaleFromContextOrSystem(FacesContext context) {
        Locale result, temp = Locale.getDefault();
        UIViewRoot root;
        result = temp;
        if (null != context && null != (root = context.getViewRoot()) && null == (result = root.getLocale())) {
            result = temp;
        }
        return result;
    }

    public static <T> Converter<T> getConverterForClass(Class<T> converterClass, FacesContext context) {
        if (converterClass == null) {
            return null;
        }
        try {
            Application application = context.getApplication();
            return application.createConverter(converterClass);
        }
        catch (Exception e) {
            return null;
        }
    }

    public static <T> Converter<T> getConverterForIdentifier(String converterId, FacesContext context) {
        if (converterId == null) {
            return null;
        }
        try {
            Application application = context.getApplication();
            return application.createConverter(converterId);
        }
        catch (Exception e) {
            return null;
        }
    }

    public static StateManager getStateManager(FacesContext context) throws FacesException {
        return context.getApplication().getStateManager();
    }

    public static Class<?> getTypeFromString(String type) throws ClassNotFoundException {
        Objects.requireNonNull(type);

        Class<?> primitiveType = primitiveTypes.get(type);
        if (primitiveType != null)
            return primitiveType;

        if ("void".equals(type)) {
            return Void.TYPE;
        }
        else if (type.indexOf('.') == -1) {
            type = "java.lang." + type;
        }

        Class<?> result = loadClass(type, Void.TYPE);
        return result;
    }

    /**
     * Returns the suffixes which identify a resource as a Facelet, being the union of {@link FacesContextParam#FACELETS_SUFFIX}, the extension entries of
     * {@link FacesContextParam#FACELETS_VIEW_MAPPINGS}, and always {@link ViewHandler#DEFAULT_FACELETS_SUFFIX}, in that precedence order.
     * <p>
     * This answers <em>whether a resource is a Facelet at all</em>, which is a wider question than whether it is reachable as a view. A template or an included
     * fragment is a Facelet without ever being requested, so the default suffix stays in this set even when the webapp declares another view suffix, and an
     * extension declared through the view mappings joins it.
     *
     * @param context the <code>FacesContext</code> for the current request
     * @return the suffixes which identify a resource as a Facelet, deduplicated and in precedence order.
     */
    public static String[] getFaceletResourceSuffixes(FacesContext context) {
        Set<String> faceletResourceSuffixes = new LinkedHashSet<>(asList(FacesContextParam.FACELETS_SUFFIX.getStringArray(context)));
        faceletResourceSuffixes.add(ViewHandler.DEFAULT_FACELETS_SUFFIX);

        for (String viewMapping : FacesContextParam.FACELETS_VIEW_MAPPINGS.getStringArray(context)) {
            if (viewMapping.length() > 1 && viewMapping.charAt(0) == '*') {
                faceletResourceSuffixes.add(viewMapping.substring(1));
            }
        }

        return faceletResourceSuffixes.toArray(String[]::new);
    }

    public static ViewHandler getViewHandler(FacesContext context) throws FacesException {
        // Get Application instance
        Application application = context.getApplication();
        assert application != null;

        // Get the ViewHandler
        ViewHandler viewHandler = application.getViewHandler();
        assert viewHandler != null;

        return viewHandler;
    }

    public static boolean componentIsDisabled(UIComponent component) {
        return toBoolean(component.getAttributes().get("disabled"), false);
    }

    public static boolean componentIsDisabledOrReadonly(UIComponent component) {
        return componentIsDisabled(component) || toBoolean(component.getAttributes().get("readonly"), false);
    }

    /**
     * Coerces a boolean-attribute value to {@code boolean} without the {@code Boolean -> String -> boolean} round-trip on the common path: an absent value
     * yields {@code defaultValue}, an already-{@code Boolean} value is returned directly, and only a non-{@code Boolean} (e.g. a literal String set on a
     * non-typed component) is parsed. Prefer the typed getter via {@code instanceof} where the concrete {@code Html*} type is known; use this for the fallback.
     */
    public static boolean toBoolean(Object value, boolean defaultValue) {
        if (value == null) {
            return defaultValue;
        }
        if (value instanceof Boolean bool) {
            return bool;
        }
        return Boolean.parseBoolean(value.toString());
    }

    // W3C XML specification refers to IETF RFC 1766 for language code
    // structure, therefore the value for the xml:lang attribute should
    // be in the form of language or language-country or
    // language-country-variant.

    public static Locale getLocaleFromString(String localeStr) throws IllegalArgumentException {
        // length must be at least 2.
        if (null == localeStr || localeStr.length() < 2) {
            throw new IllegalArgumentException("Illegal locale String: " + localeStr);
        }

        Locale result = Locale.forLanguageTag(localeStr);

        if (result == null || result.getLanguage().isEmpty()) {
            String lang = null;
            String country = null;
            String variant = null;
            char[] seps = { '-', '_' };
            int inputLength = localeStr.length();
            int i = 0;
            int j = 0;

            // to have a language, the length must be >= 2
            if (inputLength >= 2 && (i = indexOfSet(localeStr, seps, 0)) == -1) {
                // we have only Language, no country or variant
                if (2 != localeStr.length()) {
                    throw new IllegalArgumentException("Illegal locale String: " + localeStr);
                }
                lang = localeStr.toLowerCase();
            }

            // we have a separator, it must be either '-' or '_'
            if (i != -1) {
                lang = localeStr.substring(0, i);
                // look for the country sep.
                // to have a country, the length must be >= 5
                if (inputLength >= 5 && (j = indexOfSet(localeStr, seps, i + 1)) == -1) {
                    // no further separators, length must be 5
                    if (inputLength != 5) {
                        throw new IllegalArgumentException("Illegal locale String: " + localeStr);
                    }
                    country = localeStr.substring(i + 1);
                }
                if (j != -1) {
                    country = localeStr.substring(i + 1, j);
                    // if we have enough separators for language, locale,
                    // and variant, the length must be >= 8.
                    if (inputLength >= 8) {
                        variant = localeStr.substring(j + 1);
                    }
                    else {
                        throw new IllegalArgumentException("Illegal locale String: " + localeStr);
                    }
                }
            }
            if (variant != null && country != null && lang != null) {
                result = new Locale(lang, country, variant);
            }
            else if (lang != null && country != null) {
                result = new Locale(lang, country);
            }
            else if (lang != null) {
                result = new Locale(lang, "");
            }
        }

        return result;
    }

    /**
     * @param str local string
     * @param set the substring
     * @param fromIndex starting index
     * @return starting at <code>fromIndex</code>, the index of the first occurrence of any substring from <code>set</code> in <code>toSearch</code>, or -1 if
     * no such match is found
     */
    public static int indexOfSet(String str, char[] set, int fromIndex) {
        int result = -1;
        for (int i = fromIndex, len = str.length(); i < len; i++) {
            for (char c : set) {
                if (str.charAt(i) == c) {
                    result = i;
                    break;
                }
            }
            if (-1 != result) {
                break;
            }
        }
        return result;
    }

    /**
     * <p>
     * Leverage the Throwable.getStackTrace() method to produce a String version of the stack trace, with a "\n" before each line.
     * </p>
     *
     * @param e the Throwable to obtain the stacktrace from
     *
     * @return the String representation of the stack trace obtained by calling getStackTrace() on the passed in exception. If null is passed in, we return the
     * empty String.
     */
    public static String getStackTraceString(Throwable e) {
        if (null == e) {
            return EMPTY_STRING;
        }

        StackTraceElement[] stacks = e.getStackTrace();
        StringBuilder builder = new StringBuilder(1024);
        for (StackTraceElement stack : stacks) {
            builder.append(stack).append('\n');
        }
        return builder.toString();
    }

    /**
     * <p>
     * PRECONDITION: argument <code>response</code> is non-null and has a method called <code>getContentType</code> that takes no arguments and returns a
     * String, with no side-effects.
     * </p>
     *
     * <p>
     * This method allows us to get the contentType in both the servlet and portlet cases, without introducing a compile-time dependency on the portlet api.
     * </p>
     *
     * @param response the current response
     * @return the content type of the response
     */
    public static String getContentTypeFromResponse(Object response) {
        if (response == null)
            return null;
        if (response instanceof ServletResponse)
            return ((ServletResponse) response).getContentType();

        String result = null;
        try {
            Method method = ReflectionUtils.lookupMethod(response.getClass(), "getContentType", RIConstants.EMPTY_CLASS_ARGS);
            if (null != method) {
                Object obj = method.invoke(response, RIConstants.EMPTY_METH_ARGS);
                if (null != obj) {
                    result = obj.toString();
                }
            }
        }
        catch (IllegalAccessException | IllegalArgumentException | InvocationTargetException e) {
            throw new FacesException(e);
        }
        return result;
    }

    /**
     * @param name the name to check
     * @return <code>true</code> if the given name is a Java identifier
     */
    public static boolean isIdentifier(CharSequence name) {
        String id = name.toString();

        if (id.length() == 0) {
            return false;
        }
        int cp = id.codePointAt(0);
        if (!Character.isJavaIdentifierStart(cp)) {
            return false;
        }
        for (int i = Character.charCount(cp); i < id.length(); i += Character.charCount(cp)) {
            cp = id.codePointAt(i);
            if (!Character.isJavaIdentifierPart(cp)) {
                return false;
            }
        }
        return true;
    }

    /**
     * <p>
     * Splits the given string around occurrences of the given delimiter character. Unlike {@link String#split(String)} the delimiter is a character rather than
     * a regular expression, so nothing is compiled and nothing is cached. A caller that needs a real regular expression should hold its own {@link Pattern}
     * constant and call {@link Pattern#split(CharSequence)}, which compiles it once at class initialisation rather than per call.
     * </p>
     *
     * @param toSplit the string to split
     * @param delimiter the character to split around
     * @return the split result, with trailing empty strings removed
     */
    public static String[] split(String toSplit, char delimiter) {
        return split(toSplit, delimiter, 0);
    }

    /**
     * <p>
     * As {@link #split(String, char)}, limited by splitLimit, whose meaning follows {@link String#split(String, int)}: a positive limit caps the number of
     * parts and leaves the remainder in the last one, zero means no cap and discards trailing empty strings, and a negative limit means no cap and keeps them.
     * </p>
     *
     * @param toSplit the string to split
     * @param delimiter the character to split around
     * @param splitLimit split result threshold
     * @return the split result
     */
    public static String[] split(String toSplit, char delimiter, int splitLimit) {
        List<String> parts = new ArrayList<>();
        int offset = 0;

        for (int found; (found = toSplit.indexOf(delimiter, offset)) != -1;) {
            if (splitLimit > 0 && parts.size() == splitLimit - 1) {
                break;
            }
            parts.add(toSplit.substring(offset, found));
            offset = found + 1;
        }

        if (parts.isEmpty()) {
            // Nothing to split around, so the whole string is the only part -- kept even when it is itself empty,
            // which is what String.split does before it discards any trailing empty one.
            return new String[] { toSplit };
        }

        parts.add(toSplit.substring(offset));

        if (splitLimit == 0) {
            for (int last = parts.size() - 1; last >= 0 && parts.get(last).isEmpty(); last--) {
                parts.remove(last);
            }
        }

        return parts.toArray(new String[parts.size()]);
    }

    /**
     * @param resourceName the resource name, optionally carrying a query string as specified in section 2.6.1.3 "Resource Identifiers" of the Jakarta Faces
     * Specification Document
     * @return the resource name without its query string, as only the part before the '?' identifies the file
     */
    public static String removeQueryString(String resourceName) {
        if (resourceName == null) {
            return null;
        }

        int queryStringIndex = resourceName.indexOf('?');
        return queryStringIndex == -1 ? resourceName : resourceName.substring(0, queryStringIndex);
    }

    /**
     * @param resourceName the resource name, optionally carrying a query string as specified in section 2.6.1.3 "Resource Identifiers" of the Jakarta Faces
     * Specification Document
     * @return the query string of the resource name without its introducing '?', or <code>null</code> if there is none
     */
    public static String getQueryString(String resourceName) {
        if (resourceName == null) {
            return null;
        }

        int queryStringIndex = resourceName.indexOf('?');
        return queryStringIndex == -1 || queryStringIndex == resourceName.length() - 1
            ? null
            : resourceName.substring(queryStringIndex + 1);
    }

    /**
     * <p>
     * Returns the URL pattern of the {@link jakarta.faces.webapp.FacesServlet} that is executing the current request. If there are multiple URL patterns, the
     * value returned by <code>HttpServletRequest.getServletPath()</code> and <code>HttpServletRequest.getPathInfo()</code> is used to determine which mapping
     * to return.
     * </p>
     * If no mapping can be determined, it most likely means that this particular request wasn't dispatched through the
     * {@link jakarta.faces.webapp.FacesServlet}.
     *
     * @param context the {@link FacesContext} of the current request
     *
     * @return the URL pattern of the {@link jakarta.faces.webapp.FacesServlet} or <code>null</code> if no mapping can be determined
     *
     * @throws NullPointerException if <code>context</code> is null
     */
    public static HttpServletMapping getFacesMapping(FacesContext context) {
        notNull("context", context);

        return ((HttpServletRequest) context.getExternalContext().getRequest()).getHttpServletMapping();
    }

    /**
     * Checks if the FacesServlet is exact mapped to the given resource.
     * <p>
     * Not to be confused with <code>isExactMapped(String)</code>, which checks if a string representing a mapping, not a resource, is an exact mapping.
     *
     * @param viewId the view id to test
     * @return true if the FacesServlet is exact mapped to the given viewId, false otherwise
     */
    public static boolean isViewIdExactMappedToFacesServlet(String viewId) {
        return isResourceExactMappedToFacesServlet(FacesContext.getCurrentInstance().getExternalContext(), viewId);
    }

    /**
     * Checks if the FacesServlet is exact mapped to the given resource.
     * <p>
     * Not to be confused with <code>isExactMapped(String)</code>, which checks if a string representing a mapping, not a resource, is an exact mapping.
     *
     * @param externalContext the external context for this request
     * @param resource the resource to test
     * @return true if the FacesServlet is exact mapped to the given resource, false otherwise
     */
    public static boolean isResourceExactMappedToFacesServlet(ExternalContext externalContext, String resource) {
        Object context = externalContext.getContext();
        if (context instanceof ServletContext) {
            return getFacesServletMappings((ServletContext) context).contains(resource);
        }

        return false;
    }

    public static HttpServletMapping getFirstWildCardMappingToFacesServlet(ExternalContext externalContext) {
        // If needed, cache this after initialization of Faces
        Object context = externalContext.getContext();
        if (context instanceof ServletContext) {
            HttpServletMapping pathMapping = null;

            for (String mapping : getFacesServletMappings((ServletContext) context)) {
                if (!mapping.contains("*")) {
                    continue;
                }

                HttpServletMapping wildcardMapping = toWildcardMapping(mapping);
                if (wildcardMapping.getMappingMatch() == MappingMatch.EXTENSION) {
                    return wildcardMapping;
                }

                if (pathMapping == null) {
                    pathMapping = wildcardMapping;
                }
            }

            return pathMapping;
        }

        return null;
    }

    private static HttpServletMapping toWildcardMapping(String mapping) {
        return new HttpServletMapping() {

            @Override
            public String getServletName() {
                return EMPTY_STRING;
            }

            @Override
            public String getPattern() {
                return mapping;
            }

            @Override
            public String getMatchValue() {
                return null;
            }

            @Override
            public MappingMatch getMappingMatch() {
                return isPrefixMapped(mapping) ? MappingMatch.PATH : MappingMatch.EXTENSION;
            }

        };
    }

    /**
     * <p>
     * Returns true if the provided <code>url-mapping</code> is a prefix path mapping (starts with <code>/</code>).
     * </p>
     *
     * @param mapping a <code>url-pattern</code>
     * @return true if the mapping starts with <code>/</code>
     */
    public static boolean isPrefixMapped(String mapping) {
        return mapping.charAt(0) == '/';
    }

    public static boolean isSpecialAttributeName(String name) {
        boolean isSpecialAttributeName = name.equals("action") || name.equals("actionListener") || name.equals("validator")
            || name.equals("valueChangeListener");
        return isSpecialAttributeName;
    }

    /**
     * @param ctx the {@link FacesContext} for the current request
     * @param viewToRender the {@link UIViewRoot} to check
     * @return <code>true</code> if the {@link FacesContext} attributes map contains a reference to the {@link UIViewRoot}'s view ID
     */
    public static boolean isViewPopulated(FacesContext ctx, UIViewRoot viewToRender) {

        return ctx.getAttributes().containsKey(viewToRender);

    }

    /**
     * <p>
     * Flag the specified {@link UIViewRoot} as populated.
     * </p>
     *
     * @param ctx the {@link FacesContext} for the current request
     * @param viewToRender the {@link UIViewRoot} to mark as populated
     */
    public static void setViewPopulated(FacesContext ctx, UIViewRoot viewToRender) {

        ctx.getAttributes().put(viewToRender, Boolean.TRUE);

    }

    /**
     * Utility method to validate ID uniqueness for the tree represented by <code>component</code>. Whether it runs at all is up to the caller, which is the one
     * holding the answer for the view it is about to save.
     */
    public static void checkIdUniqueness(FacesContext context, UIComponent component, Set<String> componentIds) {
        // deal with children/facets that are marked transient.
        for (Iterator<UIComponent> kids = component.getFacetsAndChildren(); kids.hasNext();) {

            UIComponent kid = kids.next();
            // Skip UntargetableComponent descendants (e.g. Facelets-compiler-generated
            // UILeaf wrappers for static text/whitespace). They have auto-generated ids
            // that cannot collide via user-authored templates, and they have no
            // user-targetable descendants -- checking them is wasted work on every
            // save-view.
            if (kid instanceof UntargetableComponent) {
                continue;
            }
            // check for id uniqueness
            String id = kid.getClientId(context);
            if (componentIds.add(id)) {
                checkIdUniqueness(context, kid, componentIds);
            }
            else {
                if (LOGGER.isLoggable(Level.SEVERE)) {
                    LOGGER.log(Level.SEVERE, "faces.duplicate_component_id_error", id);

                    FastStringWriter writer = new FastStringWriter(128);
                    DebugUtil.simplePrintTree(context.getViewRoot(), id, writer);
                    LOGGER.severe(writer.toString());
                }

                String message = MessageUtils.getExceptionMessageString(MessageUtils.DUPLICATE_COMPONENT_ID_ERROR_ID, id);
                throw new IllegalStateException(message);
            }
        }
    }

    static public boolean classHasAnnotations(Class<?> clazz) {
        if (clazz != null) {
            while (clazz != Object.class) {
                try {
                    Field[] fields = clazz.getDeclaredFields();
                    for (Field field : fields) {
                        if (field.getAnnotations().length > 0) {
                            return true;
                        }
                    }

                    Method[] methods = clazz.getDeclaredMethods();
                    for (Method method : methods) {
                        if (method.getDeclaredAnnotations().length > 0) {
                            return true;
                        }
                    }
                }
                catch (NoClassDefFoundError e) {
                    if (LOGGER.isLoggable(FINE)) {
                        LOGGER.log(FINE, "Cannot inspect " + clazz + " because of missing dependency " + e.getMessage());
                    }

                    return false;
                }

                clazz = clazz.getSuperclass();
            }
        }

        return false;
    }

    /**
     * If view root is instance of naming container, return its container client id, suffixed with separator character.
     *
     * @param context Involved faces context.
     * @return The naming container prefix, or an empty string if the view root is not an instance of naming container.
     */
    public static String getNamingContainerPrefix(FacesContext context) {
        UIViewRoot viewRoot = context.getViewRoot();

        if (viewRoot == null) {
            Application application = context.getApplication();
            viewRoot = (UIViewRoot) application.createComponent(UIViewRoot.COMPONENT_TYPE);
        }

        if (viewRoot instanceof NamingContainer) {
            return viewRoot.getContainerClientId(context) + UINamingContainer.getSeparatorChar(context);
        }
        else {
            return EMPTY_STRING;
        }
    }

    public static String getViewStateId(FacesContext context) {
        final String result;
        final String viewStateCounterKey = "org.glassfish.mojarra.util.ViewStateCounterKey";
        Map<Object, Object> contextAttrs = context.getAttributes();
        Integer counter = (Integer) contextAttrs.get(viewStateCounterKey);
        if (null == counter) {
            counter = 0;
        }

        char sep = UINamingContainer.getSeparatorChar(context);
        UIViewRoot root = context.getViewRoot();
        result = root.getContainerClientId(context) + sep + ResponseStateManager.VIEW_STATE_PARAM + sep + counter;
        contextAttrs.put(viewStateCounterKey, ++counter);

        return result;
    }

    public static String getClientWindowId(FacesContext context) {
        final String result;
        final String clientWindowIdCounterKey = "org.glassfish.mojarra.util.ClientWindowCounterKey";
        Map<Object, Object> contextAttrs = context.getAttributes();
        Integer counter = (Integer) contextAttrs.get(clientWindowIdCounterKey);
        if (null == counter) {
            counter = 0;
        }

        char sep = UINamingContainer.getSeparatorChar(context);
        result = context.getViewRoot().getContainerClientId(context) + sep + ResponseStateManager.CLIENT_WINDOW_PARAM + sep + counter;
        contextAttrs.put(clientWindowIdCounterKey, ++counter);

        return result;
    }

    private static final String FACES_CONTEXT_ATTRIBUTES_DOCTYPE_KEY = Util.class.getName() + "_FACES_CONTEXT_ATTRS_DOCTYPE_KEY";

    public static void saveDOCTYPEToFacesContextAttributes(Doctype doctype) {
        FacesContext context = FacesContext.getCurrentInstance();
        if (null == context) {
            return;
        }
        Map<Object, Object> attrs = context.getAttributes();
        attrs.put(FACES_CONTEXT_ATTRIBUTES_DOCTYPE_KEY, doctype);
    }

    public static Doctype getDOCTYPEFromFacesContextAttributes(FacesContext context) {
        if (null == context) {
            return null;
        }
        Map<Object, Object> attrs = context.getAttributes();
        return (Doctype) attrs.get(FACES_CONTEXT_ATTRIBUTES_DOCTYPE_KEY);
    }

    private static final String FACES_CONTEXT_ATTRIBUTES_XMLDECL_KEY = Util.class.getName() + "_FACES_CONTEXT_ATTRS_XMLDECL_KEY";

    public static void saveXMLDECLToFacesContextAttributes(String XMLDECL) {
        FacesContext context = FacesContext.getCurrentInstance();
        if (null == context) {
            return;
        }
        Map<Object, Object> attrs = context.getAttributes();
        attrs.put(FACES_CONTEXT_ATTRIBUTES_XMLDECL_KEY, XMLDECL);

    }

    public static String getXMLDECLFromFacesContextAttributes(FacesContext context) {
        if (null == context) {
            return null;
        }
        Map<Object, Object> attrs = context.getAttributes();
        return (String) attrs.get(FACES_CONTEXT_ATTRIBUTES_XMLDECL_KEY);
    }

    public static long getLastModified(URL url) {
        long lastModified;
        URLConnection conn;
        InputStream is = null;

        try {
            conn = url.openConnection();

            if (conn instanceof JarURLConnection) {
                /*
                 * Note this is a work around for JarURLConnection since the getLastModified method is buggy. See JAVASERVERFACES-2725 and JAVASERVERFACES-2734.
                 */
                JarURLConnection jarUrlConnection = (JarURLConnection) conn;
                URL jarFileUrl = jarUrlConnection.getJarFileURL();
                URLConnection jarFileConnection = jarFileUrl.openConnection();
                lastModified = jarFileConnection.getLastModified();
                jarFileConnection.getInputStream().close();
            }
            else {
                is = conn.getInputStream();
                lastModified = conn.getLastModified();
            }
        }
        catch (Exception e) {
            throw new FacesException("Error Checking Last Modified for " + url, e);
        }
        finally {
            if (is != null) {
                try {
                    is.close();
                }
                catch (Exception e) {
                    if (LOGGER.isLoggable(Level.FINEST)) {
                        LOGGER.log(Level.FINEST, "Closing stream", e);
                    }
                }
            }
        }
        return lastModified;
    }

    /**
     * Get the faces-config.xml version (if any).
     *
     * @param facesContext the Faces context.
     * @return the version found, or "" if none found.
     */
    public static String getFacesConfigXmlVersion(FacesContext facesContext) {
        String result = "";
        InputStream stream = null;
        try {
            URL url = facesContext.getExternalContext().getResource("/WEB-INF/faces-config.xml");
            if (url != null) {
                XPathFactory factory = XPathFactory.newInstance();
                XPath xpath = factory.newXPath();
                xpath.setNamespaceContext(new JakartaNamespaceContext());
                stream = url.openStream();
                DocumentBuilderFactory dbf = createDocumentBuilderFactory();
                try {
                    dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);
                    dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
                    dbf.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);

                }
                catch (ParserConfigurationException ignored) {
                }
                dbf.setNamespaceAware(true);
                dbf.setValidating(false);
                dbf.setXIncludeAware(false);
                dbf.setExpandEntityReferences(false);
                result = xpath.evaluate(
                    "string(/" + JakartaNamespaceContext.PREFIX + ":faces-config/@version)",
                    dbf.newDocumentBuilder().parse(stream)
                );
            }
        }
        catch (MalformedURLException mue) {
        }
        catch (XPathExpressionException | IOException xpee) {
        }
        catch (Exception e) {
        }
        finally {
            if (stream != null) {
                try {
                    stream.close();
                }
                catch (IOException ignored) {
                }
            }
        }
        return result;
    }

    /**
     * Get the web.xml version (if any).
     *
     * @param facesContext the Faces context.
     * @return the version found, or "" if none found.
     */
    public static String getWebXmlVersion(FacesContext facesContext) {
        String result = "";
        InputStream stream = null;
        try {
            URL url = facesContext.getExternalContext().getResource("/WEB-INF/web.xml");
            if (url != null) {
                XPathFactory factory = XPathFactory.newInstance();
                XPath xpath = factory.newXPath();
                xpath.setNamespaceContext(new JakartaNamespaceContext());
                stream = url.openStream();
                DocumentBuilderFactory dbf = createDocumentBuilderFactory();
                try {
                    dbf.setFeature("http://xml.org/sax/features/external-general-entities", false);
                    dbf.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
                    dbf.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
                }
                catch (ParserConfigurationException ignored) {
                }
                dbf.setNamespaceAware(true);
                dbf.setValidating(false);
                dbf.setXIncludeAware(false);
                dbf.setExpandEntityReferences(false);
                result = xpath.evaluate("string(/" + JakartaNamespaceContext.PREFIX + ":web-app/@version)", dbf.newDocumentBuilder().parse(stream));
            }
        }
        catch (MalformedURLException mue) {
        }
        catch (XPathExpressionException | IOException xpee) {
        }
        catch (Exception e) {
        }
        finally {
            if (stream != null) {
                try {
                    stream.close();
                }
                catch (IOException ignored) {
                }
            }
        }
        return result;
    }

    public static class JakartaNamespaceContext implements NamespaceContext {

        public static final String PREFIX = "jakartaee";

        @Override
        public String getNamespaceURI(String prefix) {
            return FacesSchema.Schemas.JAKARTAEE_SCHEMA_DEFAULT_NS;
        }

        @Override
        public String getPrefix(String namespaceURI) {
            return PREFIX;
        }

        @Override
        public Iterator<String> getPrefixes(String namespaceURI) {
            return null;
        }

    }

    /**
     * Get the CDI bean manager.
     *
     * @param facesContext the Faces context to consult
     * @return the CDI bean manager.
     */
    public static ELAwareBeanManager getCdiBeanManager(FacesContext facesContext) {
        ELAwareBeanManager result = null;

        if (facesContext != null && facesContext.getAttributes().containsKey(CDI_BEAN_MANAGER)) {
            result = (ELAwareBeanManager) facesContext.getAttributes().get(CDI_BEAN_MANAGER);
        }
        else if (facesContext != null && facesContext.getExternalContext().getApplicationMap().containsKey(CDI_BEAN_MANAGER)) {
            result = (ELAwareBeanManager) facesContext.getExternalContext().getApplicationMap().get(CDI_BEAN_MANAGER);
        }
        else {
            try {
                result = wrapIfNeeded(InitialContext.doLookup("java:comp/BeanManager"));
            }
            catch (NamingException ne) {
                try {
                    result = wrapIfNeeded(InitialContext.doLookup("java:comp/env/BeanManager"));
                }
                catch (NamingException ne2) {
                    try {
                        result = wrapIfNeeded(CDI.current().getBeanManager());
                    }
                    catch (Exception | LinkageError e) {
                    }
                }
            }

            if (result == null && facesContext != null) {
                Map<String, Object> applicationMap = facesContext.getExternalContext().getApplicationMap();
                result = wrapIfNeeded((BeanManager) applicationMap.get("org.jboss.weld.environment.servlet.jakarta.enterprise.inject.spi.BeanManager"));
            }

            if (result != null && facesContext != null) {
                facesContext.getAttributes().put(CDI_BEAN_MANAGER, result);
                facesContext.getExternalContext().getApplicationMap().put(CDI_BEAN_MANAGER, result);
            }
        }

        if (result == null) {
            throw new IllegalStateException("CDI is not available");
        }

        return result;
    }

    private static ELAwareBeanManager wrapIfNeeded(BeanManager beanManager) {
        if (beanManager == null) {
            return null;
        }

        if (beanManager instanceof ELAwareBeanManager elAwareBeanManager) {
            return elAwareBeanManager;
        }

        return null;
    }

    @SuppressWarnings("unchecked")
    public static <T> Stream<T> stream(Object object) {
        if (object == null) {
            return Stream.empty();
        }
        else if (object instanceof Stream) {
            return (Stream<T>) object;
        }
        else if (object instanceof Collection) {
            return ((Collection<T>) object).stream(); // little bonus with sized spliterator...
        }
        else if (object instanceof Iterable) {
            return StreamSupport.stream(((Iterable<T>) object).spliterator(), false);
        }
        else if (object instanceof Map) {
            return (Stream<T>) ((Map<?, ?>) object).entrySet().stream();
        }
        else if (object instanceof int[]) {
            return (Stream<T>) Arrays.stream((int[]) object).boxed();
        }
        else if (object instanceof long[]) {
            return (Stream<T>) Arrays.stream((long[]) object).boxed();
        }
        else if (object instanceof double[]) {
            return (Stream<T>) Arrays.stream((double[]) object).boxed();
        }
        else if (object instanceof Object[]) {
            return (Stream<T>) Arrays.stream((Object[]) object);
        }
        else if (object instanceof Enumeration) { // recursive call using Enumeration.asIterator() (Java 9+)
            return stream(((Enumeration<T>) object).asIterator());
        }
        else if (object instanceof Iterator) { // Iterator<T> => Stream<T>
            return StreamSupport.stream(Spliterators.spliteratorUnknownSize((Iterator<T>) object, Spliterator.ORDERED), false);
        }
        else {
            return (Stream<T>) Stream.of(object);
        }
    }

    public static String ensureLeadingSlash(String s) {
        if (s == null || (!s.isEmpty() && s.charAt(0) == '/')) {
            return s;
        }
        else {
            return '/' + s;
        }
    }

    /**
     * Extract first numeric segment from given client ID.
     * <ul>
     * <li>'table:1:button' should return 1</li>
     * <li>'table:2' should return 2</li>
     * <li>'3:button' should return 3</li>
     * <li>'4' should return 4</li>
     * </ul>
     *
     * @param clientId the client ID
     * @param separatorChar the separator character
     * @return first numeric segment from given client ID.
     * @throws NumberFormatException when given client ID doesn't have any numeric segment at all.
     */
    public static int extractFirstNumericSegment(String clientId, char separatorChar) {
        int nextSeparatorChar = clientId.indexOf(separatorChar);

        while (!clientId.isEmpty() && !isDigit(clientId.charAt(0)) && nextSeparatorChar >= 0) {
            clientId = clientId.substring(nextSeparatorChar + 1);
            nextSeparatorChar = clientId.indexOf(separatorChar);
        }

        if (!clientId.isEmpty() && isDigit(clientId.charAt(0))) {
            String firstNumericSegment = nextSeparatorChar >= 0 ? clientId.substring(0, nextSeparatorChar) : clientId;
            return Integer.parseInt(firstNumericSegment);
        }

        throw new NumberFormatException("there is no numeric segment");
    }

    /**
     * Remembers the encoding which was set on the response, so that {@link #getResponseEncoding(FacesContext)} returns it for the remainder of the request. It
     * is normally kept in the transient state of the view root, and therefore not saved in the view state, because the next request derives the same encoding
     * again while building the view. The exception is an encoding from an expression in {@code <f:view encoding>}, which the next request may evaluate
     * differently. Then it is kept in the attributes of the view root, so that a postback still knows the encoding the submitted page was rendered with.
     *
     * @param context the {@link FacesContext} for the current request
     * @param encoding the encoding which was set on the response
     */
    public static void setResponseEncoding(FacesContext context, String encoding) {
        UIViewRoot viewRoot = context.getViewRoot();

        if (Boolean.TRUE.equals(context.getAttributes().get(FACELETS_ENCODING_DYNAMIC_KEY))) {
            viewRoot.getAttributes().put(FACELETS_ENCODING_KEY, encoding);
        }
        else {
            viewRoot.getTransientStateHelper().putTransient(FACELETS_ENCODING_KEY, encoding);
        }
    }

    /**
     * @param context the {@link FacesContext} for the current request
     * @return the encoding to be used for the response
     */
    public static String getResponseEncoding(FacesContext context) {
        return getResponseEncoding(context, null);
    }

    /**
     * @param context the {@link FacesContext} for the current request
     * @param defaultEncoding the default encoding, if any
     * @return the encoding to be used for the response
     */
    public static String getResponseEncoding(FacesContext context, String defaultEncoding) {

        // 1. First get it from viewroot, if any.
        UIViewRoot viewRoot = context.getViewRoot();

        if (viewRoot != null) {
            String encoding = (String) viewRoot.getTransientStateHelper().getTransient(FACELETS_ENCODING_KEY);

            if (encoding == null) {
                encoding = (String) viewRoot.getAttributes().get(FACELETS_ENCODING_KEY);
            }

            if (encoding != null) {
                // If found, then immediately return it, this represents either the encoding explicitly set via <f:view encoding> or the one actually set on
                // response.
                // See also ViewHandler#apply() and FaceletViewHandlingStrategy#createResponseWriter().
                return encoding;
            }
        }

        // 2. If none found then get it from context (this is set while building the view: the <f:view encoding>, else the request character encoding).
        // See also ViewHandler#apply() and EncodingHandler#apply().
        String encoding = (String) context.getAttributes().get(FACELETS_ENCODING_KEY);

        if (encoding != null && LOGGER.isLoggable(FINEST)) {
            LOGGER.log(FINEST, "Using Facelet encoding {0}", encoding);
        }

        if (encoding == null) {
            // 3. If none found then get it from request (could happen when the view isn't built yet).
            // See also ViewHandler#initView() and ViewHandler#calculateCharacterEncoding().
            encoding = context.getExternalContext().getRequestCharacterEncoding();

            if (encoding != null && LOGGER.isLoggable(FINEST)) {
                LOGGER.log(FINEST, "Using Request encoding {0}", encoding);
            }
        }

        if (encoding == null && context.getExternalContext().getSession(false) != null) {
            // 4. If still none found then get previously known request or response encoding from session.
            // See also ViewHandler#initView() and FaceletViewHandlingStrategy#renderView().
            encoding = (String) context.getExternalContext().getSessionMap().get(CHARACTER_ENCODING_KEY);

            if (encoding != null && LOGGER.isLoggable(FINEST)) {
                LOGGER.log(FINEST, "Using Session encoding {0}", encoding);
            }
        }

        if (encoding == null) {
            // 5. If still none found then fall back to specified default.
            encoding = defaultEncoding;

            if (encoding != null && !encoding.isBlank()) {
                if (LOGGER.isLoggable(FINEST)) {
                    LOGGER.log(FINEST, "Using specified default encoding {0}", encoding);
                }
            }
            else {
                // 6. If specified default is null or blank then finally fall back to hardcoded default.
                encoding = RIConstants.CHAR_ENCODING;

                if (LOGGER.isLoggable(FINEST)) {
                    LOGGER.log(FINEST, "No encoding found, defaulting to {0}", encoding);
                }
            }
        }

        return encoding;
    }

    /**
     * @param string the URL-encoded string, such as a query string parameter name or value
     * @param encoding the character encoding of the string
     * @return the URL-decoded string
     * @throws IllegalArgumentException when the string is not URL-encoded, such as a <code>%</code> without two hex digits, or when the encoding is not
     * supported
     */
    public static String urlDecode(String string, String encoding) {
        return URLDecoder.decode(string, Charset.forName(encoding));
    }

    /**
     * Answers the current request with 404 Not Found and completes the response.
     *
     * @param context the involved faces context
     */
    public static void sendNotFound(FacesContext context) {
        try {
            context.getExternalContext().responseSendError(SC_NOT_FOUND, null);
        }
        catch (IOException e) {
            throw new FacesException(e);
        }
        context.responseComplete();
    }

    public static boolean isConnectionAbort(IOException ioe) {
        if (ioe instanceof ClosedChannelException || ioe instanceof EOFException) {
            return true;
        }

        String exceptionClassName = ioe.getClass().getCanonicalName();

        if (
            exceptionClassName.equals("org.apache.catalina.connector.ClientAbortException") // Tomcat
                || exceptionClassName.equals("org.eclipse.jetty.io.EofException")
        ) { // Jetty
            return true;
        }

        String exceptionMessage = ioe.getMessage();

        if (exceptionMessage == null) {
            return false;
        }

        String lowercasedExceptionMessage = exceptionMessage.toLowerCase();

        return (lowercasedExceptionMessage.contains("connection") && lowercasedExceptionMessage.contains("abort")) // #5264 Undertow (English)
            || (lowercasedExceptionMessage.contains("connection") && lowercasedExceptionMessage.contains("closed")) // #5583 Grizzly
            || (lowercasedExceptionMessage.contains("verbindung") && lowercasedExceptionMessage.contains("abgebrochen")); // #5527 Undertow (German)
    }

}

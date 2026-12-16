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

package com.sun.faces.context;

import java.util.Enumeration;
import java.util.Iterator;
import java.util.Map;
import java.util.function.Function;

import com.sun.faces.util.Util;

import jakarta.servlet.ServletContext;

/**
 * @see jakarta.faces.context.ExternalContext#getApplicationMap()
 */
public class ApplicationMap extends BaseContextMap<Object> {

    private final ServletContext servletContext;

    // ------------------------------------------------------------ Constructors

    public ApplicationMap(ServletContext servletContext) {
        this.servletContext = servletContext;
    }

    public Object getContext() {
        return servletContext;
    }

    // -------------------------------------------------------- Methods from Map

    @Override
    public void clear() {
        for (Enumeration e = servletContext.getAttributeNames(); e.hasMoreElements();) {
            servletContext.removeAttribute((String) e.nextElement());
        }
    }

    // Supported by maps if overridden
    @Override
    public void putAll(Map t) {
        for (Iterator i = t.entrySet().iterator(); i.hasNext();) {
            Map.Entry entry = (Map.Entry) i.next();
            servletContext.setAttribute((String) entry.getKey(), entry.getValue());
        }
    }

    @Override
    public Object get(Object key) {
        Util.notNull("key", key);
        return servletContext.getAttribute(key.toString());
    }

    @Override
    public Object put(String key, Object value) {
        Util.notNull("key", key);
        Object result = servletContext.getAttribute(key);
        servletContext.setAttribute(key, value);
        return result;
    }

    @Override
    public Object remove(Object key) {
        if (key == null) {
            return null;
        }
        String keyString = key.toString();
        Object result = servletContext.getAttribute(keyString);
        servletContext.removeAttribute(keyString);
        return result;
    }

    @Override
    public boolean containsKey(Object key) {
        return servletContext.getAttribute(key.toString()) != null;
    }

    /**
     * Atomic with respect to the other invocations of {@link #putIfAbsent(String, Object)} and
     * {@link #computeIfAbsent(String, Function)} on the application map of the same web application, as the check and the
     * put happen while holding the lock of the {@link ServletContext}. The default implementation of {@link Map} is a
     * plain check-then-act.
     */
    @Override
    public Object putIfAbsent(String key, Object value) {
        Util.notNull("key", key);
        Object current = servletContext.getAttribute(key);
        if (current != null) {
            return current;
        }
        synchronized (servletContext) {
            current = servletContext.getAttribute(key);
            if (current == null) {
                servletContext.setAttribute(key, value);
            }
            return current;
        }
    }

    /**
     * Atomic with respect to the other invocations of {@link #putIfAbsent(String, Object)} and
     * {@link #computeIfAbsent(String, Function)} on the application map of the same web application, as the check and the
     * put happen while holding the lock of the {@link ServletContext}. The mapping function is invoked while holding that
     * lock: it may access other keys of this map, but it must not wait for another thread which needs that lock.
     */
    @Override
    public Object computeIfAbsent(String key, Function<? super String, ?> mappingFunction) {
        Util.notNull("key", key);
        Util.notNull("mappingFunction", mappingFunction);
        Object current = servletContext.getAttribute(key);
        if (current != null) {
            return current;
        }
        synchronized (servletContext) {
            current = servletContext.getAttribute(key);
            if (current == null) {
                current = mappingFunction.apply(key);
                if (current != null) {
                    servletContext.setAttribute(key, current);
                }
            }
            return current;
        }
    }

    @Override
    public boolean equals(Object obj) {
        return !(obj == null || !(obj instanceof ApplicationMap)) && super.equals(obj);
    }

    @Override
    public int hashCode() {
        int hashCode = 7 * servletContext.hashCode();
        for (Iterator i = entrySet().iterator(); i.hasNext();) {
            hashCode += i.next().hashCode();
        }
        return hashCode;
    }

    // --------------------------------------------- Methods from BaseContextMap

    @Override
    protected Iterator<Map.Entry<String, Object>> getEntryIterator() {
        return new EntryIterator(servletContext.getAttributeNames());
    }

    @Override
    protected Iterator<String> getKeyIterator() {
        return new KeyIterator(servletContext.getAttributeNames());
    }

    @Override
    protected Iterator<Object> getValueIterator() {
        return new ValueIterator(servletContext.getAttributeNames());
    }

} // END ApplicationMap

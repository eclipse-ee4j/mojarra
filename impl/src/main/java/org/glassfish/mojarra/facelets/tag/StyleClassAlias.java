/*
 * Copyright (c) 2026 Contributors to the Eclipse Foundation.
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

package org.glassfish.mojarra.facelets.tag;

/**
 * The <code>class</code> attribute of a component tag is an alias of <code>styleClass</code>, because <code>Object.getClass()</code> rules out a component
 * property named <code>class</code>.
 */
public final class StyleClassAlias {

    private static final String ALIAS = "class";
    private static final String PROPERTY = "styleClass";

    private StyleClassAlias() {
    }

    /**
     * Returns the name of the component property or attribute which the given tag attribute name stands for.
     *
     * @param name the tag attribute name, may be <code>null</code>
     * @return <code>styleClass</code> if the given name is <code>class</code>, else the given name itself
     */
    public static String resolve(String name) {
        return ALIAS.equals(name) ? PROPERTY : name;
    }

}

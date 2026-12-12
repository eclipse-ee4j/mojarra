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

package org.glassfish.mojarra.application.resource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;

import org.junit.jupiter.api.Test;

/**
 * A resource which is not in a library can be copied, as the lookup of a resource without its locale prefix does.
 */
class ResourceInfoTest {

    @Test
    void resourceWithoutLibraryCanBeCopied() {
        ResourceInfo resource = new ResourceInfo(null, "name.css", null, mock(ResourceHelper.class));

        ResourceInfo copy = new ResourceInfo(resource, false);

        assertNull(copy.getLibraryInfo());
        assertEquals("name.css", copy.getName());
    }

}

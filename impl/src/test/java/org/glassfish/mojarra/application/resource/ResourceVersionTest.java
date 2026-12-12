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
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * A resource version file with a file extension counts only when that extension is the one of the resource name, so that for example
 * <code>resources/lib/script.js/1_2.xhtml</code> is never served as <code>script.js</code>. Jakarta Faces, section "Libraries of Localized and Versioned
 * Resources".
 */
class ResourceVersionTest {

    private final ResourceHelper helper = mock(WebappResourceHelper.class, CALLS_REAL_METHODS);

    @Test
    void resourceVersionIgnoresFilesWithOtherExtension() {
        VersionInfo version = helper.getResourceVersion(List.of("/resources/lib/r.js/1_1.js", "/resources/lib/r.js/1_2.xhtml"), "r.js");

        assertEquals("1_1", version.getVersion());
        assertEquals("js", version.getExtension());
    }

    @Test
    void resourceVersionWithoutExtensionCounts() {
        VersionInfo version = helper.getResourceVersion(List.of("/resources/lib/r.js/1_1.js", "/resources/lib/r.js/1_2"), "r.js");

        assertEquals("1_2", version.getVersion());
    }

    @Test
    void resourceVersionOfOtherExtensionOnlyIsNone() {
        assertNull(helper.getResourceVersion(List.of("/resources/plib/1_0/y.js/2_0.properties"), "y.js"));
    }

}

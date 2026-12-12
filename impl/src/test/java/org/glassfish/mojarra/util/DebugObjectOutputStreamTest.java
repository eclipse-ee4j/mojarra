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

package org.glassfish.mojarra.util;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.io.ByteArrayOutputStream;
import java.io.NotSerializableException;
import java.io.ObjectOutputStream;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * The stream works when <code>java.base</code> does not open <code>java.io</code>, as on an embedded runtime, and its stack then ends in the object which could
 * not be serialized.
 */
class DebugObjectOutputStreamTest {

    @Test
    void theStackEndsInTheObjectWhichCouldNotBeSerialized() throws Exception {
        assumeFalse(ObjectOutputStream.class.getModule().isOpen("java.io", DebugObjectOutputStream.class.getModule()), "java.io is not opened");
        Object offender = new Object();
        List<Object> state = new ArrayList<>(List.of("serializable", offender));

        try (DebugObjectOutputStream out = new DebugObjectOutputStream(new ByteArrayOutputStream())) {
            assertThrows(NotSerializableException.class, () -> out.writeObject(state));

            assertSame(offender, out.getStack().get(out.getStack().size() - 1));
        }
    }

}

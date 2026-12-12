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

package org.glassfish.mojarra.renderkit;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.stream.IntStream;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;

import org.glassfish.mojarra.context.ApplicationMap;
import org.glassfish.mojarra.junit.ConcurrentCalls;
import org.glassfish.mojarra.junit.LogRecords;
import org.glassfish.mojarra.mock.MockServletContext;
import org.glassfish.mojarra.util.FacesLogger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class ByteArrayGuardTest {

    private static final SecretKey KEY = new SecretKeySpec(new byte[] { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16 }, "AES");

    private FacesContext context;

    @BeforeEach
    void setUp() {
        context = mock(FacesContext.class);
        when(context.getExternalContext()).thenReturn(mock(ExternalContext.class));
    }

    @Test
    void roundTrip() {
        ByteArrayGuard guard = new ByteArrayGuard();
        byte[] state = "view state".getBytes(UTF_8);

        assertArrayEquals(state, guard.decrypt(context, guard.encrypt(context, state)));
    }

    /**
     * Every server of a cluster with the same configured key reads the states of the others.
     */
    @Test
    void stateEncryptedWithSameKeyIsReadByOtherGuard() {
        byte[] state = "view state".getBytes(UTF_8);

        assertArrayEquals(state, new ByteArrayGuard(KEY).decrypt(context, new ByteArrayGuard(KEY).encrypt(context, state)));
    }

    /**
     * Every state helper of an application gets the same guard, so that a generated key is shared by them, and each application gets its own guard.
     */
    @Test
    void guardIsSharedWithinApplicationOnly() {
        ExternalContext application = mock(ExternalContext.class);
        when(application.getApplicationMap()).thenReturn(new HashMap<>());
        ExternalContext otherApplication = mock(ExternalContext.class);
        when(otherApplication.getApplicationMap()).thenReturn(new HashMap<>());

        assertSame(ByteArrayGuard.getInstance(application), ByteArrayGuard.getInstance(application));
        assertNotSame(ByteArrayGuard.getInstance(application), ByteArrayGuard.getInstance(otherApplication));
    }

    /**
     * A restarted application gets a new guard, and with it a new generated key.
     */
    @Test
    void clearedApplicationGetsNewGuard() {
        MockServletContext servletContext = new MockServletContext();
        ExternalContext application = mock(ExternalContext.class);
        when(application.getApplicationMap()).thenReturn(new ApplicationMap(servletContext));
        ByteArrayGuard guard = ByteArrayGuard.getInstance(application);

        ByteArrayGuard.clear(servletContext);

        assertNotSame(guard, ByteArrayGuard.getInstance(application));
    }

    /**
     * The key is never put into the session, where it would be stored and replicated with the session.
     */
    @Test
    void sessionIsNotUsed() {
        ByteArrayGuard guard = new ByteArrayGuard(KEY);

        guard.decrypt(context, guard.encrypt(context, "view state".getBytes(UTF_8)));

        verifyNoInteractions(context.getExternalContext());
    }

    /**
     * The key for the encryption and the key for the MAC are derived from the configured key with HMAC-SHA256 over a label each, so that no key is used for
     * both, and the configured key is used for neither.
     */
    @ParameterizedTest
    @ValueSource(ints = { 16, 24, 32 })
    void stateIsProtectedWithKeysDerivedFromConfiguredKey(int keyLength) throws Exception {
        SecretKey key = new SecretKeySpec(Arrays.copyOf(KEY.getEncoded(), keyLength), "AES");
        byte[] state = "view state".getBytes(UTF_8);
        byte[] issued = new ByteArrayGuard(key).encrypt(context, state);
        byte[] mac = Arrays.copyOfRange(issued, 0, ByteArrayGuard.MAC_LENGTH);
        byte[] iv = Arrays.copyOfRange(issued, ByteArrayGuard.MAC_LENGTH, ByteArrayGuard.MAC_LENGTH + ByteArrayGuard.IV_LENGTH);
        byte[] data = Arrays.copyOfRange(issued, ByteArrayGuard.MAC_LENGTH + ByteArrayGuard.IV_LENGTH, issued.length);
        byte[] macKey = hmac(key.getEncoded(), "mac".getBytes(UTF_8));
        byte[] encryptionKey = Arrays.copyOf(hmac(key.getEncoded(), "encryption".getBytes(UTF_8)), keyLength);

        assertArrayEquals(mac, hmac(macKey, iv, data));
        assertFalse(MessageDigest.isEqual(mac, hmac(key.getEncoded(), iv, data)));
        Cipher cipher = Cipher.getInstance("AES/CBC/PKCS5Padding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(encryptionKey, "AES"), new IvParameterSpec(iv));
        assertArrayEquals(state, cipher.doFinal(data));
    }

    /**
     * A key which could not be obtained leaves the guard unable to encrypt and decrypt, without throwing.
     */
    @Test
    void guardWithoutKeyNeitherEncryptsNorDecrypts() {
        ByteArrayGuard guard = new ByteArrayGuard(null);

        assertNull(guard.encrypt(context, "view state".getBytes(UTF_8)));
        assertNull(guard.decrypt(context, new byte[ByteArrayGuard.MAC_LENGTH + ByteArrayGuard.IV_LENGTH + ByteArrayGuard.IV_LENGTH]));
    }

    private static byte[] hmac(byte[] key, byte[]... parts) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        for (byte[] part : parts) {
            mac.update(part);
        }
        return mac.doFinal();
    }

    /**
     * A state whose encrypted data differs from what encryption produced fails the MAC check, and must not leave the guard unable to decrypt valid states
     * afterwards.
     */
    @Test
    void validStateIsAcceptedAfterRejectedOne() {
        ByteArrayGuard guard = new ByteArrayGuard();
        byte[] state = "view state".getBytes(UTF_8);
        byte[] issued = guard.encrypt(context, state);
        byte[] modified = issued.clone();
        modified[modified.length - 1] ^= 0x01;

        for (int i = 0; i < 3; i++) {
            assertNull(guard.decrypt(context, modified));
            assertArrayEquals(state, guard.decrypt(context, issued));
        }
    }

    /**
     * A state encrypted with another key, e.g. by another server or before a restart, fails the MAC check. This is otherwise only visible as a
     * ViewExpiredException, so the guard must log a warning which is visible by default, names the "MAC did not verify" symptom, and points to the
     * faces/ClientSideSecretKey env-entry.
     */
    @Test
    void stateEncryptedWithOtherKeyLogsWarningPointingToSecretKey() {
        byte[] issued = new ByteArrayGuard().encrypt(context, "view state".getBytes(UTF_8));
        ByteArrayGuard otherServer = new ByteArrayGuard();

        List<LogRecord> warnings = LogRecords.capture(FacesLogger.RENDERKIT.getLogger(), Level.WARNING, () -> assertNull(otherServer.decrypt(context, issued)));

        assertEquals(1, warnings.size(), "one warning per rejected state");
        String message = warnings.get(0).getMessage();
        assertTrue(message.startsWith("MAC did not verify!"), message);
        assertTrue(message.contains("faces/ClientSideSecretKey"), message);
    }

    /**
     * A state which is too short to hold the MAC and the IV is any client's input, and is rejected like any other state which fails the MAC check.
     */
    @ParameterizedTest
    @MethodSource("tooShortLengths")
    void stateTooShortForMacAndIvIsRejected(int length) {
        assertNull(new ByteArrayGuard().decrypt(context, new byte[length]));
    }

    static IntStream tooShortLengths() {
        return IntStream.of(0, 1, ByteArrayGuard.MAC_LENGTH + ByteArrayGuard.IV_LENGTH - 1);
    }

    /**
     * One guard serves all requests of the application, so concurrent calls must not interfere.
     */
    @Test
    void concurrentCallsRoundTrip() throws Exception {
        ByteArrayGuard guard = new ByteArrayGuard();

        ConcurrentCalls.run(id -> {
            byte[] state = id.getBytes(UTF_8);
            assertArrayEquals(state, guard.decrypt(context, guard.encrypt(context, state)));
        });
    }

}

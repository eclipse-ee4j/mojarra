/*
 * Copyright (c) 2021 Contributors to the Eclipse Foundation.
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

package org.glassfish.mojarra.renderkit;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.logging.Level;
import java.util.logging.Logger;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import javax.naming.InitialContext;
import javax.naming.NamingException;

import jakarta.faces.FacesException;
import jakarta.faces.context.ExternalContext;
import jakarta.faces.context.FacesContext;
import jakarta.servlet.ServletContext;

import org.glassfish.mojarra.util.CryptoPool;
import org.glassfish.mojarra.util.FacesLogger;

/**
 * <p>
 * This utility class is to provide both encryption and decryption <code>Ciphers</code> to <code>ResponseStateManager</code> implementations wishing to provide
 * encryption support.
 * </p>
 *
 * <p>
 * The algorithm used to encrypt byte array is AES with CBC.
 * </p>
 *
 * <p>
 * Original author Inderjeet Singh, J2EE Blue Prints Team. Modified to suit Faces needs.
 * </p>
 */
public final class ByteArrayGuard {

    // Log instance for this class
    private static final Logger LOGGER = FacesLogger.RENDERKIT.getLogger();

    static final int MAC_LENGTH = 32;
    private static final int KEY_LENGTH = 128;
    static final int IV_LENGTH = 16;

    private static final String KEY_ALGORITHM = "AES";
    private static final String CIPHER_CODE = "AES/CBC/PKCS5Padding";
    private static final String MAC_CODE = "HmacSHA256";
    private static final String APPLICATION_KEY = ByteArrayGuard.class.getName();
    private static final String ENCRYPTION_UNAVAILABLE = "Unexpected exception initializing encryption. State can neither be encrypted nor decrypted.";
    private static final byte[] ENCRYPTION_KEY_LABEL = "encryption".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] MAC_KEY_LABEL = "mac".getBytes(StandardCharsets.US_ASCII);
    private static final String MAC_DID_NOT_VERIFY = "MAC did not verify! The state was encrypted with another key, e.g. by another server or before a"
        + " restart, or it was tampered with. Set a fixed AES key in the faces/ClientSideSecretKey env-entry.";
    private static final SecureRandom RANDOM = new SecureRandom();
    private final CryptoPool<CipherAndMac> ciphersAndMacs = new CryptoPool<>(
        () -> new CipherAndMac(Cipher.getInstance(CIPHER_CODE), Mac.getInstance(MAC_CODE))
    );
    private final SecretKey encryptionKey;
    private final SecretKey macKey;

    // ------------------------------------------------------------ Constructors

    /**
     * Creates a guard with the AES key of the <code>faces/ClientSideSecretKey</code> env-entry, or with a generated AES key when there is no such env-entry.
     * The guard of the application is obtained with {@link #getInstance(ExternalContext)}.
     */
    ByteArrayGuard() {
        this(getSecretKey());
    }

    /**
     * Creates a guard with the given AES key. The keys for encryption and for the MAC are derived from it, so that neither is used for both.
     *
     * @param secretKey the AES key, or <code>null</code> when it could not be obtained, in which case encrypt and decrypt return <code>null</code>
     */
    ByteArrayGuard(SecretKey secretKey) {
        SecretKey derivedEncryptionKey = null;
        SecretKey derivedMacKey = null;

        if (secretKey != null) {
            try {
                derivedEncryptionKey = deriveKey(secretKey, ENCRYPTION_KEY_LABEL, secretKey.getEncoded().length, KEY_ALGORITHM);
                derivedMacKey = deriveKey(secretKey, MAC_KEY_LABEL, MAC_LENGTH, MAC_CODE);
            }
            catch (GeneralSecurityException e) {
                LOGGER.log(Level.SEVERE, ENCRYPTION_UNAVAILABLE, e);
            }
        }

        encryptionKey = derivedEncryptionKey;
        macKey = derivedMacKey;
    }

    // ---------------------------------------------------------- Public Methods

    /**
     * Returns the guard of the application, so that every state helper of the application uses the same key, also when the key is generated.
     *
     * @param externalContext the external context of the application
     * @return the guard of the application, created at the first call
     */
    public static synchronized ByteArrayGuard getInstance(ExternalContext externalContext) {
        return (ByteArrayGuard) externalContext.getApplicationMap().computeIfAbsent(APPLICATION_KEY, key -> new ByteArrayGuard());
    }

    /**
     * Removes the guard of the application, so that a restarted application creates a new one.
     *
     * @param servletContext the servlet context of the application
     */
    public static void clear(ServletContext servletContext) {
        servletContext.removeAttribute(APPLICATION_KEY);
    }

    /**
     * This method: Encrypts bytes using a cipher. Generates MAC for intialization vector of the cipher Generates MAC for encrypted data Returns a byte array
     * consisting of the following concatenated together: |MAC for cnrypted Data | MAC for Init Vector | Encrypted Data |
     *
     * @param bytes The byte array to be encrypted.
     * @return the encrypted byte array.
     */
    public byte[] encrypt(FacesContext facesContext, byte[] bytes) {
        try {
            // Generate IV
            byte[] iv = new byte[16];
            RANDOM.nextBytes(iv);
            IvParameterSpec ivspec = new IvParameterSpec(iv);
            return ciphersAndMacs.apply(crypto -> {
                crypto.cipher.init(Cipher.ENCRYPT_MODE, encryptionKey, ivspec);
                crypto.mac.init(macKey);
                crypto.mac.update(iv);
                // encrypt the plaintext
                byte[] encdata = crypto.cipher.doFinal(bytes);
                byte[] macBytes = crypto.mac.doFinal(encdata);
                byte[] tmp = concatBytes(macBytes, iv);
                return concatBytes(tmp, encdata);
            });
        }
        catch (GeneralSecurityException | IllegalStateException e) {
            LOGGER.log(Level.SEVERE, "Encrypting state failed.", e);
            return null;
        }
    }

    /**
     * This method decrypts the provided byte array. The decryption is only performed if the regenerated MAC is the same as the MAC for the received value.
     *
     * @param bytes Encrypted byte array to be decrypted.
     * @return Decrypted byte array.
     */
    public byte[] decrypt(FacesContext facesContext, byte[] bytes) {
        if (bytes.length < MAC_LENGTH + IV_LENGTH) {
            LOGGER.fine("Client state is too short to hold a MAC and an IV.");
            return null;
        }

        try {
            // Extract MAC
            byte[] macBytes = new byte[MAC_LENGTH];
            System.arraycopy(bytes, 0, macBytes, 0, macBytes.length);

            // Extract IV
            byte[] iv = new byte[IV_LENGTH];
            System.arraycopy(bytes, macBytes.length, iv, 0, iv.length);

            // Extract encrypted data
            byte[] encdata = new byte[bytes.length - macBytes.length - iv.length];
            System.arraycopy(bytes, macBytes.length + iv.length, encdata, 0, encdata.length);

            IvParameterSpec ivspec = new IvParameterSpec(iv);
            return ciphersAndMacs.apply(crypto -> {
                crypto.cipher.init(Cipher.DECRYPT_MODE, encryptionKey, ivspec);

                // verify MAC by regenerating it and comparing it with the received value
                crypto.mac.init(macKey);
                crypto.mac.update(iv);
                crypto.mac.update(encdata);
                byte[] macBytesCalculated = crypto.mac.doFinal();
                if (areArrayEqualsConstantTime(macBytes, macBytesCalculated)) {
                    // continue only if the MAC was valid
                    return crypto.cipher.doFinal(encdata);
                }
                else {
                    LOGGER.warning(MAC_DID_NOT_VERIFY);
                    return null;
                }
            });
        }
        catch (GeneralSecurityException | IllegalStateException e) {
            LOGGER.log(Level.WARNING, "Decrypting state failed.", e);
            return null; // Signal to Faces runtime
        }
    }

    private boolean areArrayEqualsConstantTime(byte[] array1, byte[] array2) {
        boolean result = true;
        for (int i = 0; i < array1.length; i++) {
            if (array1[i] != array2[i]) {
                result = false;
            }
        }
        return result;
    }

    // --------------------------------------------------------- Private Methods

    /**
     * @return the AES key of the <code>faces/ClientSideSecretKey</code> env-entry, or a generated AES key when there is no such env-entry, or <code>null</code>
     * when neither can be obtained
     */
    private static SecretKey getSecretKey() {
        try {
            SecretKey configuredKey = lookupConfiguredKey();
            if (configuredKey != null) {
                return configuredKey;
            }

            KeyGenerator kg = KeyGenerator.getInstance(KEY_ALGORITHM);
            kg.init(KEY_LENGTH);
            return kg.generateKey();
        }
        catch (Exception e) {
            LOGGER.log(Level.SEVERE, ENCRYPTION_UNAVAILABLE, e);
            return null;
        }
    }

    /**
     * @return the AES key of the <code>faces/ClientSideSecretKey</code> env-entry, or <code>null</code> when there is no such env-entry
     */
    private static SecretKey lookupConfiguredKey() {
        try {
            String encodedKeyArray = (String) new InitialContext().lookup("java:comp/env/faces/ClientSideSecretKey");
            return new SecretKeySpec(Base64.getDecoder().decode(encodedKeyArray), KEY_ALGORITHM);
        }
        catch (NamingException exception) {
            LOGGER.log(Level.FINEST, "Unable to find the encoded key.", exception);
            return null;
        }
    }

    /**
     * Derives a key from the given key with HMAC-SHA256 over the given label.
     *
     * @return HMAC-SHA256 of the label, keyed with the given key, truncated or zero-padded to <code>length</code> bytes
     */
    private static SecretKey deriveKey(SecretKey key, byte[] label, int length, String algorithm) throws GeneralSecurityException {
        Mac mac = Mac.getInstance(MAC_CODE);
        mac.init(new SecretKeySpec(key.getEncoded(), MAC_CODE));
        return new SecretKeySpec(Arrays.copyOf(mac.doFinal(label), length), algorithm);
    }

    /**
     * This method concatenates two byte arrays
     *
     * @return a byte array of array1||array2
     * @param array1 first byte array to be concatenated
     * @param array2 second byte array to be concatenated
     */
    private static byte[] concatBytes(byte[] array1, byte[] array2) {
        byte[] cBytes = new byte[array1.length + array2.length];
        try {
            System.arraycopy(array1, 0, cBytes, 0, array1.length);
            System.arraycopy(array2, 0, cBytes, array1.length, array2.length);
        }
        catch (Exception e) {
            throw new FacesException(e);
        }
        return cBytes;
    }

    private static final class CipherAndMac {

        private final Cipher cipher;
        private final Mac mac;

        private CipherAndMac(Cipher cipher, Mac mac) {
            this.cipher = cipher;
            this.mac = mac;
        }

    }

}

package com.shyid.common.crypto;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/**
 * AES-256-GCM encryption for secrets at rest (TOTP seeds, third-party tokens).
 * The key comes from SHYID_ENCRYPTION_KEY (32 bytes, base64). When the key is
 * not configured the cipher falls back to a per-boot random key so local
 * development keeps working; production must set the variable.
 */
public final class AesGcmUtil {

    private static final int IV_LENGTH = 12;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKey key;

    public AesGcmUtil(String base64Key) {
        this.key = deriveKey(base64Key);
    }

    public String encrypt(String plaintext) {
        try {
            byte[] iv = new byte[IV_LENGTH];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
            byte[] cipherText = cipher.doFinal(plaintext.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            byte[] combined = new byte[iv.length + cipherText.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(cipherText, 0, combined, iv.length, cipherText.length);
            return Base64.getEncoder().encodeToString(combined);
        } catch (Exception ex) {
            throw new IllegalStateException("AES-GCM encryption failed", ex);
        }
    }

    public String decrypt(String cipherBase64) {
        try {
            byte[] combined = Base64.getDecoder().decode(cipherBase64);
            if (combined.length <= IV_LENGTH) {
                throw new IllegalArgumentException("Cipher text too short");
            }
            GCMParameterSpec spec = new GCMParameterSpec(TAG_BITS, combined, 0, IV_LENGTH);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key, spec);
            byte[] plain = cipher.doFinal(combined, IV_LENGTH, combined.length - IV_LENGTH);
            return new String(plain, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception ex) {
            throw new IllegalStateException("AES-GCM decryption failed", ex);
        }
    }

    private static SecretKey deriveKey(String base64Key) {
        byte[] keyBytes;
        if (base64Key == null || base64Key.isBlank()) {
            keyBytes = new byte[32];
            RANDOM.nextBytes(keyBytes);
        } else {
            byte[] decoded = Base64.getDecoder().decode(base64Key.trim());
            if (decoded.length < 16) {
                throw new IllegalArgumentException("SHYID_ENCRYPTION_KEY must be at least 16 bytes of base64");
            }
            keyBytes = Arrays.copyOf(decoded, 32);
            if (decoded.length < 32) {
                keyBytes = sha256(decoded);
            }
        }
        return new SecretKeySpec(keyBytes, "AES");
    }

    private static byte[] sha256(byte[] value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}

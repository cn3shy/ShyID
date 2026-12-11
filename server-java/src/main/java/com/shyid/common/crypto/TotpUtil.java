package com.shyid.common.crypto;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HexFormat;

/**
 * RFC 6238 TOTP (SHA-1, 30-second step, 6 digits) plus Base32 helpers and
 * otpauth:// URI building. Self-contained; no external dependency.
 */
public final class TotpUtil {

    public static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final long STEP_SECONDS = 30;
    private static final int DIGITS = 6;
    private static final int ALLOWED_DRIFT = 1;
    private static final SecureRandom RANDOM = new SecureRandom();

    private TotpUtil() {
    }

    /** Random secret, Base32 encoded (RFC 4648, no padding). */
    public static String generateSecret() {
        byte[] bytes = new byte[20];
        RANDOM.nextBytes(bytes);
        return base32Encode(bytes);
    }

    public static boolean verify(String secret, int code) {
        if (code < 0 || code > 999_999) {
            return false;
        }
        long counter = currentCounter();
        for (int drift = -ALLOWED_DRIFT; drift <= ALLOWED_DRIFT; drift++) {
            if (hotp(secret, counter + drift) == code) {
                return true;
            }
        }
        return false;
    }

    public static String otpauthUri(String issuer, String accountName, String secret) {
        String label = URLEncoder.encode(issuer + ":" + accountName, StandardCharsets.UTF_8);
        String issuerParam = URLEncoder.encode(issuer, StandardCharsets.UTF_8);
        return URI.create("otpauth://totp/" + label
                + "?secret=" + secret
                + "&issuer=" + issuerParam
                + "&algorithm=SHA1&digits=" + DIGITS + "&period=" + STEP_SECONDS).toString();
    }

    /** 8 groups of 4 hex-ish characters; only the SHA-256 hash is stored. */
    public static String generateRecoveryCode() {
        StringBuilder value = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            if (i > 0) {
                value.append('-');
            }
            for (int j = 0; j < 4; j++) {
                value.append(Character.toLowerCase(BASE32_ALPHABET.charAt(RANDOM.nextInt(32))));
            }
        }
        return value.toString();
    }

    static long currentCounter() {
        return System.currentTimeMillis() / 1000 / STEP_SECONDS;
    }

    static int hotp(String base32Secret, long counter) {
        byte[] key = base32Decode(base32Secret);
        byte[] data = new byte[8];
        for (int i = 7; i >= 0; i--) {
            data[i] = (byte) (counter & 0xff);
            counter >>>= 8;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(data);
            int offset = hash[hash.length - 1] & 0x0f;
            int binary = ((hash[offset] & 0x7f) << 24)
                    | ((hash[offset + 1] & 0xff) << 16)
                    | ((hash[offset + 2] & 0xff) << 8)
                    | (hash[offset + 3] & 0xff);
            return binary % (int) Math.pow(10, DIGITS);
        } catch (Exception ex) {
            throw new IllegalStateException("TOTP computation failed", ex);
        }
    }

    static String base32Encode(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        int buffer = 0;
        int bits = 0;
        for (byte b : bytes) {
            buffer = (buffer << 8) | (b & 0xff);
            bits += 8;
            while (bits >= 5) {
                out.append(BASE32_ALPHABET.charAt((buffer >>> (bits - 5)) & 31));
                bits -= 5;
            }
        }
        if (bits > 0) {
            out.append(BASE32_ALPHABET.charAt((buffer << (5 - bits)) & 31));
        }
        return out.toString();
    }

    static byte[] base32Decode(String value) {
        String input = value.trim().replace("=", "").toUpperCase(java.util.Locale.ROOT);
        byte[] out = new byte[input.length() * 5 / 8];
        int buffer = 0;
        int bits = 0;
        int index = 0;
        for (char c : input.toCharArray()) {
            int position = BASE32_ALPHABET.indexOf(c);
            if (position < 0) {
                throw new IllegalArgumentException("Invalid Base32 character");
            }
            buffer = (buffer << 5) | position;
            bits += 5;
            if (bits >= 8) {
                out[index++] = (byte) ((buffer >>> (bits - 8)) & 0xff);
                bits -= 8;
            }
        }
        if (HexFormat.of().formatHex(out).isEmpty()) {
            throw new IllegalArgumentException("Empty Base32 secret");
        }
        return out;
    }
}

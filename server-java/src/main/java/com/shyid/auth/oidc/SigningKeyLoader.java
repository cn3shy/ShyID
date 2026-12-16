package com.shyid.auth.oidc;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.RSAKey;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;

final class SigningKeyLoader {

    private static final int MIN_RSA_BITS = 2048;

    record LoadedKey(RSAKey key, boolean persistent) {
    }

    private SigningKeyLoader() {
    }

    static LoadedKey load(String inlineKey, String keyPath, String configuredKeyId)
            throws IOException, GeneralSecurityException, JOSEException {
        String material = inlineKey == null ? "" : inlineKey.trim();
        String path = keyPath == null ? "" : keyPath.trim();
        if (!material.isEmpty() && !path.isEmpty()) {
            throw new IllegalArgumentException(
                    "SHYID_JWT_PRIVATE_KEY 与 SHYID_JWT_PRIVATE_KEY_PATH 只能配置一个");
        }
        if (material.isEmpty() && !path.isEmpty()) {
            material = Files.readString(Path.of(path), StandardCharsets.UTF_8).trim();
        }
        if (material.isEmpty()) {
            return new LoadedKey(ephemeralKey(), false);
        }
        RSAKey parsed = material.contains("-----BEGIN ")
                ? parsePem(material)
                : parseBase64(material);
        validateKeySize(parsed);
        return new LoadedKey(withKeyId(parsed, configuredKeyId), true);
    }

    private static RSAKey parsePem(String material) throws GeneralSecurityException {
        String normalized = material.replace("\r\n", "\n").trim();
        String begin = "-----BEGIN PRIVATE KEY-----";
        String end = "-----END PRIVATE KEY-----";
        if (!normalized.startsWith(begin) || !normalized.endsWith(end)) {
            throw new IllegalArgumentException(
                    "JWT 签名私钥必须是 PKCS#8 PEM（BEGIN PRIVATE KEY）");
        }
        String encoded = normalized.substring(begin.length(), normalized.length() - end.length())
                .replaceAll("\\s", "");
        try {
            return parsePkcs8(Base64.getDecoder().decode(encoded));
        } catch (GeneralSecurityException exception) {
            throw new IllegalArgumentException("JWT 签名私钥不是有效的 PKCS#8 RSA 私钥", exception);
        }
    }

    private static RSAKey parseBase64(String material)
            throws GeneralSecurityException {
        byte[] encoded;
        try {
            encoded = Base64.getMimeDecoder().decode(material);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("JWT 签名私钥不是有效的 Base64 数据", exception);
        }
        return parsePkcs8(encoded);
    }

    private static RSAKey parsePkcs8(byte[] encoded) throws GeneralSecurityException {
        KeyFactory keyFactory = KeyFactory.getInstance("RSA");
        if (!(keyFactory.generatePrivate(new PKCS8EncodedKeySpec(encoded))
                instanceof RSAPrivateCrtKey privateKey)) {
            throw new IllegalArgumentException("JWT 签名私钥必须是 PKCS#8 RSA 私钥");
        }
        RSAPublicKey publicKey = (RSAPublicKey) keyFactory.generatePublic(
                new RSAPublicKeySpec(privateKey.getModulus(), privateKey.getPublicExponent()));
        return new RSAKey.Builder(publicKey).privateKey(privateKey).build();
    }

    private static RSAKey ephemeralKey() throws GeneralSecurityException {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(MIN_RSA_BITS);
        KeyPair keyPair = generator.generateKeyPair();
        RSAKey key = new RSAKey.Builder((RSAPublicKey) keyPair.getPublic())
                .privateKey(keyPair.getPrivate())
                .build();
        return withKeyId(key, null);
    }

    private static RSAKey withKeyId(RSAKey key, String configuredKeyId)
            throws GeneralSecurityException {
        String keyId = configuredKeyId == null ? "" : configuredKeyId.trim();
        if (keyId.isEmpty()) {
            keyId = key.getKeyID();
        }
        if (keyId == null || keyId.isBlank()) {
            try {
                keyId = key.computeThumbprint().toString();
            } catch (JOSEException exception) {
                throw new GeneralSecurityException("无法计算 JWT 签名密钥指纹", exception);
            }
        }
        return new RSAKey.Builder(key).keyID(keyId).build();
    }

    private static void validateKeySize(RSAKey key) throws JOSEException {
        int bits = key.toRSAPublicKey().getModulus().bitLength();
        if (bits < MIN_RSA_BITS) {
            throw new IllegalArgumentException("JWT 签名私钥长度至少需要 2048 位");
        }
    }
}

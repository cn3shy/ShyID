package com.shyid.auth.oidc;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SigningKeyLoaderTest {

    @Test
    void loadsPersistentPkcs8KeyFromBase64() throws Exception {
        KeyPair keyPair = rsaKeyPair(2048);
        String encoded = Base64.getEncoder().encodeToString(keyPair.getPrivate().getEncoded());

        SigningKeyLoader.LoadedKey loaded =
                SigningKeyLoader.load(encoded, null, "shyid-test");

        assertThat(loaded.persistent()).isTrue();
        assertThat(loaded.key().getKeyID()).isEqualTo("shyid-test");
        assertThat(loaded.key().isPrivate()).isTrue();
        assertThat(loaded.key().toRSAPublicKey().getModulus())
                .isEqualTo(((RSAPublicKey) keyPair.getPublic()).getModulus());
    }

    @Test
    void loadsPersistentPkcs8KeyFromPemFile(@TempDir Path tempDir) throws Exception {
        KeyPair keyPair = rsaKeyPair(2048);
        String pem = "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII))
                        .encodeToString(keyPair.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n";
        Path keyFile = tempDir.resolve("jwt-private.pem");
        Files.writeString(keyFile, pem, StandardCharsets.UTF_8);

        SigningKeyLoader.LoadedKey loaded =
                SigningKeyLoader.load(null, keyFile.toString(), null);

        assertThat(loaded.persistent()).isTrue();
        assertThat(loaded.key().isPrivate()).isTrue();
        assertThat(loaded.key().getKeyID()).isNotBlank();
        assertThat(loaded.key().toRSAPublicKey().getModulus().bitLength()).isGreaterThanOrEqualTo(2048);
    }

    @Test
    void generatesEphemeralKeyWhenNoKeyIsConfigured() throws Exception {
        SigningKeyLoader.LoadedKey loaded = SigningKeyLoader.load(null, null, "ignored-for-ephemeral");

        assertThat(loaded.persistent()).isFalse();
        assertThat(loaded.key().isPrivate()).isTrue();
        assertThat(loaded.key().getKeyID()).isNotBlank();
        assertThat(loaded.key().getKeyID()).isNotEqualTo("ignored-for-ephemeral");
        assertThat(loaded.key().toRSAPublicKey().getModulus().bitLength()).isGreaterThanOrEqualTo(2048);
    }

    @Test
    void rejectsWeakKey() throws Exception {
        KeyPair keyPair = rsaKeyPair(1024);
        String encoded = Base64.getEncoder().encodeToString(keyPair.getPrivate().getEncoded());

        assertThatThrownBy(() -> SigningKeyLoader.load(encoded, null, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("2048");
    }

    @Test
    void rejectsAmbiguousConfiguration() {
        assertThatThrownBy(() -> SigningKeyLoader.load("inline", "/tmp/key.pem", null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("只能配置一个");
    }

    private KeyPair rsaKeyPair(int bits) throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(bits);
        return generator.generateKeyPair();
    }
}

package com.shyid.common.config;

import com.shyid.common.crypto.AesGcmUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CryptoConfig {

    private static final Logger log = LoggerFactory.getLogger(CryptoConfig.class);

    @Bean
    AesGcmUtil aesGcmUtil(ShyIdProperties properties) {
        if (properties.encryptionKey() == null || properties.encryptionKey().isBlank()) {
            log.warn("SHYID_ENCRYPTION_KEY is not set; using an ephemeral key that rotates "
                    + "on restart. Encrypted values (TOTP seeds) will become unreadable.");
        }
        return new AesGcmUtil(properties.encryptionKey());
    }
}

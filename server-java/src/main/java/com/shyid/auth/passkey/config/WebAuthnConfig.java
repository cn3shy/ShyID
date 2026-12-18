package com.shyid.auth.passkey.config;

import com.shyid.common.config.ShyIdProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.web.webauthn.api.AuthenticatorSelectionCriteria;
import org.springframework.security.web.webauthn.api.ResidentKeyRequirement;
import org.springframework.security.web.webauthn.api.UserVerificationRequirement;
import org.springframework.security.web.webauthn.authentication.HttpSessionPublicKeyCredentialRequestOptionsRepository;
import org.springframework.security.web.webauthn.jackson.WebauthnJacksonModule;
import org.springframework.security.web.webauthn.management.JdbcUserCredentialRepository;
import org.springframework.security.web.webauthn.management.PublicKeyCredentialUserEntityRepository;
import org.springframework.security.web.webauthn.management.UserCredentialRepository;
import org.springframework.security.web.webauthn.management.WebAuthnRelyingPartyOperations;
import org.springframework.security.web.webauthn.management.Webauthn4JRelyingPartyOperations;
import org.springframework.security.web.webauthn.registration.HttpSessionPublicKeyCredentialCreationOptionsRepository;

@Configuration
public class WebAuthnConfig {

    @Bean
    WebauthnJacksonModule webAuthnJacksonModule() {
        return new WebauthnJacksonModule();
    }

    @Bean
    UserCredentialRepository userCredentialRepository(JdbcTemplate jdbcTemplate) {
        return new JdbcUserCredentialRepository(jdbcTemplate);
    }

    @Bean
    WebAuthnRelyingPartyOperations webAuthnRelyingPartyOperations(
            PublicKeyCredentialUserEntityRepository userEntityRepository,
            UserCredentialRepository credentialRepository,
            ShyIdProperties properties) {
        Webauthn4JRelyingPartyOperations operations = new Webauthn4JRelyingPartyOperations(
                userEntityRepository,
                credentialRepository,
                org.springframework.security.web.webauthn.api.PublicKeyCredentialRpEntity
                        .builder()
                        .id(properties.webAuthn().rpId())
                        .name(properties.webAuthn().rpName())
                        .build(),
                new java.util.HashSet<>(properties.webAuthn().allowedOrigins()));
        operations.setCustomizeCreationOptions(options -> options.authenticatorSelection(
                AuthenticatorSelectionCriteria.builder()
                        .residentKey(ResidentKeyRequirement.REQUIRED)
                        .userVerification(UserVerificationRequirement.REQUIRED)
                        .build()));
        operations.setCustomizeRequestOptions(options ->
                options.userVerification(UserVerificationRequirement.REQUIRED));
        return operations;
    }

    @Bean
    HttpSessionPublicKeyCredentialCreationOptionsRepository creationOptionsRepository() {
        HttpSessionPublicKeyCredentialCreationOptionsRepository repository =
                new HttpSessionPublicKeyCredentialCreationOptionsRepository();
        repository.setAttrName("shyid.webauthn.creation.options");
        return repository;
    }

    @Bean
    HttpSessionPublicKeyCredentialRequestOptionsRepository requestOptionsRepository() {
        HttpSessionPublicKeyCredentialRequestOptionsRepository repository =
                new HttpSessionPublicKeyCredentialRequestOptionsRepository();
        repository.setAttrName("shyid.webauthn.request.options");
        return repository;
    }
}

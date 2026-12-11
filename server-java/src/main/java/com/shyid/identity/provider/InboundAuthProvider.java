package com.shyid.identity.provider;

/**
 * Inbound third-party login (design 4.5). Implementations translate ShyID's
 * redirect + callback into a verified external identity. WeChat needs a
 * dedicated adapter (non-standard response) and lands with merchant
 * credentials; GitHub and generic OIDC ship here.
 */
public interface InboundAuthProvider {

    String id();

    String displayName();

    boolean isConfigured();

    /** Redirect target for the browser (authorize URL with state). */
    String authorizationUrl(String state, String redirectUri);

    /** Exchanges the code for a verified identity snapshot. */
    ExternalIdentity exchange(String code, String redirectUri);

    record ExternalIdentity(String providerUserId, String unionId,
                            String displayName, String avatarUrl) {
    }
}

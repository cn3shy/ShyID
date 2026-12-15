package com.shyid.auth.controller;

import com.shyid.auth.oidc.OAuthScopeCatalog;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/oauth-scopes")
public class OAuthScopeController {

    @GetMapping
    public List<OAuthScopeCatalog.ScopeDefinition> list() {
        return OAuthScopeCatalog.definitions();
    }
}

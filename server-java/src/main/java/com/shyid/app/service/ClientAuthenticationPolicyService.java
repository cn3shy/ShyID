package com.shyid.app.service;

import com.shyid.app.mapper.AppClientMapper;
import com.shyid.app.model.AppClient;
import org.springframework.stereotype.Service;

@Service
public class ClientAuthenticationPolicyService {

    private final AppClientMapper appClientMapper;

    public ClientAuthenticationPolicyService(AppClientMapper appClientMapper) {
        this.appClientMapper = appClientMapper;
    }

    public boolean requiresMfa(String clientId) {
        AppClient client = appClientMapper.findByClientId(clientId);
        return client != null && client.enabled && client.requireMfa;
    }
}

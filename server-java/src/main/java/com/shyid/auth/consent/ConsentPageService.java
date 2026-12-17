package com.shyid.auth.consent;

import com.shyid.app.dto.AppJoinRequestResponse;
import com.shyid.app.mapper.AppClientMapper;
import com.shyid.app.mapper.AppMapper;
import com.shyid.app.model.App;
import com.shyid.app.model.AppClient;
import com.shyid.app.service.AppJoinRequestService;
import com.shyid.app.service.IdentityScopeService;
import com.shyid.common.error.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

@Service
public class ConsentPageService {

    public record AppInfo(String id, String name, String logoUrl, String description) {
    }

    private final AppClientMapper appClientMapper;
    private final AppMapper appMapper;
    private final IdentityScopeService identityScopeService;
    private final AppJoinRequestService joinRequestService;

    public ConsentPageService(AppClientMapper appClientMapper,
                              AppMapper appMapper,
                              IdentityScopeService identityScopeService,
                              AppJoinRequestService joinRequestService) {
        this.appClientMapper = appClientMapper;
        this.appMapper = appMapper;
        this.identityScopeService = identityScopeService;
        this.joinRequestService = joinRequestService;
    }

    public AppInfo findApp(String clientId) {
        App app = findAppByClient(clientId);
        if (app == null) {
            return null;
        }
        return new AppInfo(app.id, app.name, app.logoUrl, app.description);
    }

    public boolean canChooseRole(String clientId, String userId) {
        App app = findAppByClient(clientId);
        return app != null && identityScopeService.canChooseRole(app, userId);
    }

    public AppJoinRequestService.JoinState joinState(String clientId, String userId) {
        App app = findAppByClient(clientId);
        if (app == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "unknown_client", "未知的 OAuth 客户端");
        }
        return joinRequestService.joinState(app.id, userId);
    }

    public AppJoinRequestResponse submitJoinRequest(String clientId, String userId, String note) {
        App app = findAppByClient(clientId);
        if (app == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "unknown_client", "未知的 OAuth 客户端");
        }
        return joinRequestService.submit(app.id, userId, note);
    }

    private App findAppByClient(String clientId) {
        AppClient mapping = appClientMapper.findByClientId(clientId);
        return mapping == null ? null : appMapper.selectById(mapping.appId);
    }
}

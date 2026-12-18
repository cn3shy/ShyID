package com.shyid.app.service;

import com.shyid.app.dto.AppResponse;
import com.shyid.app.dto.AppJoinRequestResponse;
import com.shyid.app.dto.ClientResponse;
import com.shyid.app.dto.ClientDiagnosticsResponse;
import com.shyid.app.dto.ClientSecretResponse;
import com.shyid.app.dto.CreateAppRequest;
import com.shyid.app.dto.CreateClientRequest;
import com.shyid.app.dto.MembershipResponse;
import com.shyid.app.dto.UpdateAppRequest;
import com.shyid.app.dto.UpdateClientRequest;
import com.shyid.app.dto.UpdateMembershipRequest;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
public class DeveloperAppService {

    private final AdminAppService appService;
    private final AdminMembershipService membershipService;
    private final AppJoinRequestService joinRequestService;

    public DeveloperAppService(AdminAppService appService,
                               AdminMembershipService membershipService,
                               AppJoinRequestService joinRequestService) {
        this.appService = appService;
        this.membershipService = membershipService;
        this.joinRequestService = joinRequestService;
    }

    public List<AppResponse> listApps(String ownerId) {
        return appService.listAppsByOwner(ownerId);
    }

    public AppResponse createApp(CreateAppRequest request, String ownerId) {
        return appService.createApp(request, ownerId, false);
    }

    public AppResponse updateApp(String appId, UpdateAppRequest request, String ownerId) {
        appService.requireOwnedApp(appId, ownerId);
        return appService.updateApp(appId, request, ownerId, false);
    }

    public List<ClientResponse> listClients(String appId, String ownerId) {
        appService.requireOwnedApp(appId, ownerId);
        return appService.listClients(appId);
    }

    public ClientResponse createClient(String appId, CreateClientRequest request, String ownerId) {
        appService.requireOwnedApp(appId, ownerId);
        return appService.createClient(appId, request, ownerId);
    }

    public ClientResponse updateClient(String appId, String clientId,
                                       UpdateClientRequest request, String ownerId) {
        appService.requireOwnedApp(appId, ownerId);
        return appService.updateClient(appId, clientId, request, ownerId);
    }

    public ClientSecretResponse rotateClientSecret(String appId, String clientId,
                                                   String ownerId) {
        appService.requireOwnedApp(appId, ownerId);
        return appService.rotateClientSecret(appId, clientId, ownerId);
    }

    public void archiveClient(String appId, String clientId, String ownerId) {
        appService.requireOwnedApp(appId, ownerId);
        appService.archiveClient(appId, clientId, ownerId);
    }

    public ClientDiagnosticsResponse diagnoseClient(String appId, String clientId,
                                                    String ownerId) {
        appService.requireOwnedApp(appId, ownerId);
        return appService.diagnoseClient(appId, clientId);
    }

    public List<MembershipResponse> listMembers(String appId, String ownerId) {
        appService.requireOwnedApp(appId, ownerId);
        return membershipService.listMembers(appId);
    }

    public MembershipResponse updateMember(String appId, String userId,
                                           UpdateMembershipRequest request, String ownerId,
                                           boolean actorIsShyIdOwner) {
        appService.requireOwnedApp(appId, ownerId);
        return membershipService.updateMember(appId, userId, request, ownerId, actorIsShyIdOwner);
    }

    public void removeMember(String appId, String userId, String ownerId) {
        appService.requireOwnedApp(appId, ownerId);
        membershipService.removeMember(appId, userId, ownerId);
    }

    public List<AppJoinRequestResponse> listJoinRequests(String appId, String ownerId) {
        appService.requireOwnedApp(appId, ownerId);
        return joinRequestService.listPending(appId);
    }

    public AppJoinRequestResponse reviewJoinRequest(String appId, long requestId,
                                                    String decision, String ownerId) {
        appService.requireOwnedApp(appId, ownerId);
        return joinRequestService.review(appId, requestId, decision, ownerId);
    }
}

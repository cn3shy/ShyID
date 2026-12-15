package com.shyid.app.service;

import com.shyid.app.dto.AppResponse;
import com.shyid.app.dto.ClientResponse;
import com.shyid.app.dto.CreateAppRequest;
import com.shyid.app.dto.CreateClientRequest;
import com.shyid.app.dto.CreateMembershipRequest;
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

    public DeveloperAppService(AdminAppService appService,
                               AdminMembershipService membershipService) {
        this.appService = appService;
        this.membershipService = membershipService;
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

    public List<MembershipResponse> listMembers(String appId, String ownerId) {
        appService.requireOwnedApp(appId, ownerId);
        return membershipService.listMembers(appId);
    }

    public MembershipResponse addMember(String appId, CreateMembershipRequest request,
                                        String ownerId, boolean actorIsShyIdOwner) {
        appService.requireOwnedApp(appId, ownerId);
        return membershipService.addMember(appId, request, ownerId, actorIsShyIdOwner);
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
}

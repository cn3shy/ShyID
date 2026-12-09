package com.shyid.admin.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.shyid.admin.dto.InviteResponse;
import com.shyid.admin.dto.CreateInviteRequest;
import com.shyid.common.audit.AuditService;
import com.shyid.common.error.ApiException;
import com.shyid.user.dto.CreatedInvite;
import com.shyid.user.mapper.InviteMapper;
import com.shyid.user.model.Invite;
import com.shyid.user.service.InviteService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class AdminInviteService {

    private final InviteMapper inviteMapper;
    private final InviteService inviteService;
    private final AuditService auditService;

    public AdminInviteService(InviteMapper inviteMapper, InviteService inviteService,
                              AuditService auditService) {
        this.inviteMapper = inviteMapper;
        this.inviteService = inviteService;
        this.auditService = auditService;
    }

    public List<InviteResponse> list() {
        return inviteMapper.selectList(new QueryWrapper<Invite>().orderByDesc("created_at"))
                .stream().map(this::toResponse).toList();
    }

    @Transactional
    public CreatedInvite create(CreateInviteRequest request, String actorId) {
        int maxUses = request.maxUses() == null ? 1 : request.maxUses();
        CreatedInvite invite = inviteService.createInvite(actorId, maxUses, request.expiresAt());
        auditService.record(actorId, "admin.invite_created", "INVITE", invite.codeHash(), null, null);
        return invite;
    }

    @Transactional
    public InviteResponse setDisabled(String codeHash, boolean disabled, String actorId) {
        Invite invite = require(codeHash);
        invite.setDisabled(disabled);
        inviteMapper.updateById(invite);
        auditService.record(actorId, disabled ? "admin.invite_disabled" : "admin.invite_enabled",
                "INVITE", codeHash, null, null);
        return toResponse(invite);
    }

    @Transactional
    public void delete(String codeHash, String actorId) {
        require(codeHash);
        inviteMapper.deleteById(codeHash);
        auditService.record(actorId, "admin.invite_deleted", "INVITE", codeHash, null, null);
    }

    private Invite require(String codeHash) {
        Invite invite = inviteMapper.selectById(codeHash);
        if (invite == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "invite_not_found", "没有找到这个邀请码");
        }
        return invite;
    }

    private InviteResponse toResponse(Invite invite) {
        return new InviteResponse(invite.getCodeHash(), invite.getMaxUses(), invite.getUsedCount(),
                invite.getExpiresAt(), invite.isDisabled(), invite.getCreatedAt());
    }
}

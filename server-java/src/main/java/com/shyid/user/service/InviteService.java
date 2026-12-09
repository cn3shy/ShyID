package com.shyid.user.service;

import com.shyid.common.crypto.HashUtil;
import com.shyid.common.error.ApiException;
import com.shyid.user.dto.CreatedInvite;
import com.shyid.user.mapper.InviteMapper;
import com.shyid.user.model.Invite;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;

@Service
public class InviteService {

    private final InviteMapper inviteMapper;
    private final SecureRandom random = new SecureRandom();

    public InviteService(InviteMapper inviteMapper) {
        this.inviteMapper = inviteMapper;
    }

    public CreatedInvite createInvite(String createdBy, int maxUses, Instant expiresAt) {
        int normalizedMaxUses = Math.max(1, Math.min(maxUses, 1000));
        byte[] bytes = new byte[24];
        random.nextBytes(bytes);
        String code = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String codeHash = HashUtil.sha256Hex(code);

        Invite invite = new Invite();
        invite.setCodeHash(codeHash);
        invite.setCreatedBy(createdBy);
        invite.setMaxUses(normalizedMaxUses);
        invite.setUsedCount(0);
        invite.setExpiresAt(expiresAt);
        invite.setDisabled(false);
        invite.setCreatedAt(Instant.now());
        inviteMapper.insert(invite);

        return new CreatedInvite(code, codeHash, normalizedMaxUses, expiresAt);
    }

    /**
     * Locks and consumes one use of an invite. Must run inside the caller's
     * transaction so a failed registration rolls the use back.
     */
    public void consume(String code) {
        if (code == null || code.isBlank()) {
            throw invalidInvite();
        }
        String codeHash = HashUtil.sha256Hex(code.trim());
        Invite invite = inviteMapper.lockByCodeHash(codeHash);
        if (invite == null
                || invite.isDisabled()
                || invite.getUsedCount() >= invite.getMaxUses()
                || (invite.getExpiresAt() != null && invite.getExpiresAt().isBefore(Instant.now()))) {
            throw invalidInvite();
        }
        if (inviteMapper.consume(codeHash) != 1) {
            throw invalidInvite();
        }
    }

    private ApiException invalidInvite() {
        return new ApiException(HttpStatus.BAD_REQUEST, "invite_invalid",
                "这个邀请码不能用，请向给你邀请码的人确认");
    }
}

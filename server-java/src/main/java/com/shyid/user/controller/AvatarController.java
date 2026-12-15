package com.shyid.user.controller;

import com.shyid.user.service.AvatarService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
public class AvatarController {

    private final AvatarService avatarService;

    public AvatarController(AvatarService avatarService) {
        this.avatarService = avatarService;
    }

    @GetMapping("/api/v1/avatars/{userId}")
    public ResponseEntity<byte[]> get(@PathVariable String userId) {
        AvatarService.AvatarData avatar = avatarService.load(userId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(avatar.contentType()))
                .cacheControl(CacheControl.maxAge(java.time.Duration.ofMinutes(5)).cachePublic())
                .eTag('"' + UUID.nameUUIDFromBytes(avatar.data()).toString() + '"')
                .body(avatar.data());
    }
}

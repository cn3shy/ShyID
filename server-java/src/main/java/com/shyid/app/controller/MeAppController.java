package com.shyid.app.controller;

import com.shyid.app.dto.MyAppResponse;
import com.shyid.app.service.MyAppService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/me/apps")
public class MeAppController {

    private final MyAppService myAppService;

    public MeAppController(MyAppService myAppService) {
        this.myAppService = myAppService;
    }

    @GetMapping
    public List<MyAppResponse> list(@AuthenticationPrincipal
                                    org.springframework.security.core.userdetails.User principal) {
        return myAppService.list(principal.getUsername());
    }

    @DeleteMapping("/{appId}/consent")
    public ResponseEntity<Void> revoke(@AuthenticationPrincipal
                                       org.springframework.security.core.userdetails.User principal,
                                       @PathVariable String appId) {
        myAppService.revoke(principal.getUsername(), appId);
        return ResponseEntity.noContent().build();
    }
}

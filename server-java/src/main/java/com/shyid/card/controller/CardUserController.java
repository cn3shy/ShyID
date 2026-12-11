package com.shyid.card.controller;

import com.shyid.card.model.Card;
import com.shyid.card.service.CardService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.User;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class CardUserController {

    private final CardService cardService;

    public CardUserController(CardService cardService) {
        this.cardService = cardService;
    }

    public record RedeemRequest(@NotBlank @Size(max = 64) String code) {
    }

    @PostMapping("/api/v1/cards/redeem")
    public ResponseEntity<CardService.RedeemResult> redeem(
            @AuthenticationPrincipal User principal,
            @RequestBody RedeemRequest request,
            jakarta.servlet.http.HttpServletRequest httpRequest) {
        CardService.RedeemResult result = cardService.redeem(principal.getUsername(),
                request.code(),
                com.shyid.common.crypto.HashUtil.sha256Hex(httpRequest.getRemoteAddr()));
        return ResponseEntity.status(HttpStatus.CREATED)
                .header("Cache-Control", "no-store")
                .body(result);
    }

    @GetMapping("/api/v1/me/cards")
    public List<Card> myCards(@AuthenticationPrincipal User principal) {
        return cardService.myCards(principal.getUsername());
    }
}

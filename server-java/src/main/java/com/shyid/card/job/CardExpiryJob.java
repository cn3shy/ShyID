package com.shyid.card.job;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.shyid.card.mapper.CardMapper;
import com.shyid.card.model.Card;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/** Marks ACTIVE cards past expires_at as EXPIRED (design 7.4). */
@Component
public class CardExpiryJob {

    private final CardMapper cardMapper;

    public CardExpiryJob(CardMapper cardMapper) {
        this.cardMapper = cardMapper;
    }

    @Scheduled(initialDelay = 90_000, fixedDelay = 600_000)
    @Transactional
    public void expireDueCards() {
        cardMapper.update(new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<Card>()
                .eq("status", "ACTIVE")
                .isNotNull("expires_at")
                .lt("expires_at", Instant.now())
                .set("status", "EXPIRED")
                .set("updated_at", Instant.now()));
    }
}

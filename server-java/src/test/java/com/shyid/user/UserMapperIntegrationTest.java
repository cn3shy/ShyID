package com.shyid.user;

import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("local")
@Transactional
class UserMapperIntegrationTest {

    @Autowired
    private UserMapper userMapper;

    @Test
    void insertsAndFindsUserByCaseInsensitiveUsername() {
        String id = UUID.randomUUID().toString();
        String username = "Shy" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        Instant now = Instant.now();
        User user = new User();
        user.setId(id);
        user.setUsername(username);
        user.setDisplayName("Shy友");
        user.setPasswordHash("{argon2}placeholder");
        user.setMustChangePassword(false);
        user.setEmailVerified(false);
        user.setRole("USER");
        user.setStatus("ACTIVE");
        user.setCreatedAt(now);
        user.setUpdatedAt(now);

        assertThat(userMapper.insert(user)).isEqualTo(1);

        User found = userMapper.findByUsername(username.toLowerCase());
        assertThat(found).isNotNull();
        assertThat(found.getId()).isEqualTo(id);
        assertThat(found.getUsername()).isEqualTo(username);
        assertThat(found.getCreatedAt()).isNotNull();
    }
}

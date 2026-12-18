package com.shyid.auth.passkey;

import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import org.springframework.security.web.webauthn.api.Bytes;
import org.springframework.security.web.webauthn.api.ImmutablePublicKeyCredentialUserEntity;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialUserEntity;
import org.springframework.security.web.webauthn.management.PublicKeyCredentialUserEntityRepository;
import org.springframework.stereotype.Repository;

import java.nio.charset.StandardCharsets;

@Repository
public class UserEntityRepository implements PublicKeyCredentialUserEntityRepository {

    private final UserMapper userMapper;

    public UserEntityRepository(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    @Override
    public PublicKeyCredentialUserEntity findById(Bytes id) {
        User user = userMapper.selectById(new String(id.getBytes(), StandardCharsets.UTF_8));
        return user == null ? null : entity(user);
    }

    @Override
    public PublicKeyCredentialUserEntity findByUsername(String username) {
        User user = userMapper.selectById(username);
        if (user == null) {
            user = userMapper.findByUsername(username);
        }
        return user == null ? null : entity(user);
    }

    @Override
    public void save(PublicKeyCredentialUserEntity user) {
        // User entities are projections of the existing ShyID users table.
    }

    @Override
    public void delete(Bytes id) {
        // Credentials are managed independently; users use the normal account lifecycle.
    }

    private PublicKeyCredentialUserEntity entity(User user) {
        return ImmutablePublicKeyCredentialUserEntity.builder()
                .id(new Bytes(user.getId().getBytes(StandardCharsets.UTF_8)))
                .name(user.getUsername())
                .displayName(user.getDisplayName())
                .build();
    }
}

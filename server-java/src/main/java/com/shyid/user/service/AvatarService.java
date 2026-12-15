package com.shyid.user.service;

import com.shyid.common.error.ApiException;
import com.shyid.user.mapper.UserMapper;
import com.shyid.user.model.User;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Instant;
import java.util.Locale;
import java.util.Set;

@Service
public class AvatarService {

    private static final long MAX_BYTES = 2 * 1024 * 1024;
    private static final Set<String> ALLOWED_TYPES = Set.of("image/jpeg", "image/png", "image/webp");

    private final UserMapper userMapper;

    public AvatarService(UserMapper userMapper) {
        this.userMapper = userMapper;
    }

    public record AvatarData(byte[] data, String contentType) {
    }

    public AvatarData load(String userId) {
        User user = userMapper.selectById(userId);
        if (user == null || user.getAvatarData() == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "avatar_not_found", "还没有上传头像");
        }
        return new AvatarData(user.getAvatarData(), user.getAvatarContentType());
    }

    @Transactional
    public void update(String userId, MultipartFile file) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "user_not_found", "没有找到这个 Shy友");
        }
        if (file == null || file.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "avatar_required", "请选择头像文件");
        }
        if (file.getSize() > MAX_BYTES) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "avatar_too_large", "头像不能超过 2MB");
        }
        String contentType = file.getContentType() == null
                ? "" : file.getContentType().toLowerCase(Locale.ROOT);
        if (!ALLOWED_TYPES.contains(contentType)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "avatar_type_invalid",
                    "头像只支持 JPG、PNG 或 WebP");
        }
        try {
            user.setAvatarData(file.getBytes());
        } catch (IOException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "avatar_read_failed", "头像读取失败");
        }
        user.setAvatarContentType(contentType);
        user.setAvatarUpdatedAt(Instant.now());
        user.setUpdatedAt(Instant.now());
        userMapper.updateById(user);
    }
}

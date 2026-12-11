package com.shyid.identity.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.shyid.identity.model.UserIdentity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface UserIdentityMapper extends BaseMapper<UserIdentity> {

    @Select("SELECT * FROM user_identities "
            + "WHERE provider = #{provider} AND provider_user_id = #{providerUserId}")
    UserIdentity findByProvider(@Param("provider") String provider,
                                @Param("providerUserId") String providerUserId);
}

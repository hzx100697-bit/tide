package com.tide.module.auth.mapper;

import com.tide.module.auth.entity.User;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 用户 Mapper。一方法一 SQL，SQL 在 resources/mapper/auth/UserMapper.xml。 */
@Mapper
public interface UserMapper {

    User selectByUsername(@Param("username") String username);

    User selectByPhone(@Param("phone") String phone);

    User selectById(@Param("id") Long id);

    int insert(User user);

    int updatePassword(@Param("id") Long id, @Param("passwordHash") String passwordHash);

    int updateVerify(@Param("id") Long id,
                     @Param("verifyStatus") String verifyStatus,
                     @Param("ageGroup") String ageGroup);
}

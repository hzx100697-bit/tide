package com.tide.module.auth.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户实体，对应 user 表。
 *
 * <p>注意：本类<b>不得直接返回前端</b>——含 passwordHash、deleted、version。
 * 返回前必须转成 UserVO（见 3.3 节 DTO/Entity/VO 三分）。
 */
@Data
public class User {

    private Long id;
    private String username;
    private String phone;
    private String passwordHash;
    private String nickname;
    private String avatarUrl;
    private String role;
    private String verifyStatus;
    private String ageGroup;
    private String status;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;
    private Integer version;
}

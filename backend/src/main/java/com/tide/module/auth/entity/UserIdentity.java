package com.tide.module.auth.entity;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 实名信息（FR-04）。身份证号只以 SHA-256 摘要形式存在，明文不落库。 */
@Data
public class UserIdentity {
    private Long id;
    private Long userId;
    /** 姓名脱敏后的展示值，如「何**」 */
    private String realNameEnc;
    /** SHA-256(salt + 身份证号)，用于查重与「同一证件只能认证一个账号」 */
    private String idCardEnc;
    private LocalDate birthDate;
    private String verifyStatus;
    private LocalDateTime verifyAt;
    private String rejectReason;
    private Integer failCount;
    private LocalDateTime lockedUntil;
}

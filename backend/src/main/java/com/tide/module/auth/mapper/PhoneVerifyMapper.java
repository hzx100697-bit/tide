package com.tide.module.auth.mapper;

import com.tide.module.auth.entity.PhoneVerify;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;

/** 短信验证码 Mapper。 */
@Mapper
public interface PhoneVerifyMapper {

    int insert(PhoneVerify v);

    /**
     * 取该手机号 + 场景下<B>最新一条未使用</B>的验证码。
     *
     * <p>按 created_at DESC 取最新，而不是随便取一条：
     * 用户连续点两次「获取验证码」时，库里会有两条有效记录，
     * 只有最新那条才是用户刚收到的那条，取旧的就永远校验不过。
     */
    PhoneVerify selectLatestUnused(@Param("phone") String phone,
                                   @Param("scene") String scene);

    /** 本地最近一次发送时间，用于 60 秒重发间隔判断 */
    LocalDateTime selectLastSentAt(@Param("phone") String phone,
                                   @Param("scene") String scene);

    /** 当日发送条数，用于单 IP / 单号码的日上限 */
    int countSentToday(@Param("phone") String phone,
                       @Param("scene") String scene,
                       @Param("since") LocalDateTime since);

    /** 标记已使用。带 used = 0 条件，防止并发下同一个码被用两次 */
    int markUsed(@Param("id") Long id);

    /** 把该手机号 + 场景下所有未用记录作废，用于「发新码即废旧码」 */
    int invalidateAll(@Param("phone") String phone,
                      @Param("scene") String scene);
}

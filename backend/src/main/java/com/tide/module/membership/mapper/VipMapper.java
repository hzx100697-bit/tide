package com.tide.module.membership.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/** 会员权益查询 Mapper。 */
@Mapper
public interface VipMapper {

    /**
     * 当前是否处于有效会员区间。
     *
     * <p>用 {@code NOW()} 在数据库侧判定，而不是先查出来再在 Java 里比较——
     * 应用服务器与数据库的时钟可能有偏差（容器时区、NTP 不同步），
     * 让唯一的时间源做判定，避免「服务端说还有 3 分钟、数据库说过期了」这类争议。
     *
     * <p>{@code end_at > NOW()} 而不是 {@code >=}：到期瞬间即失效，不给 1 毫秒宽限。
     */
    int countActive(@Param("userId") Long userId);
}

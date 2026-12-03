package com.tide.module.exercise.selfindex;

import com.tide.common.result.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 自助索引接口（FR-69，附录 A 对应 GET /self-help-index）。
 *
 * <p><b>本接口不扣配额、不调模型</b>，只读内存中的静态索引。
 * 这三个性质决定了它可以被高频调用而无成本——也是它敢放在首页第一位的原因。
 *
 * <p>关于是否匿名开放：骨架阶段<b>仍要求登录</b>（拦截器白名单未包含本路径）。
 * 原因是前端本页在登录后的布局内，匿名开放会增加一条无谓的鉴权分支。
 * 如果后续要把它做成「未注册也能查」的获客入口，需要同时在拦截器白名单
 * 加上 {@code /api/v1/self-help-index}，并确认索引内容不含任何用户数据——
 * 当前实现满足这一条件，因此这个改动是安全的。
 *
 * <p>性能目标 &lt; 50ms（AC-38）：数据全在内存，无 IO、无网络、无锁。
 */
@RestController
@RequestMapping("/api/v1/self-help-index")
@RequiredArgsConstructor
public class SelfIndexController {

    private final SelfIndexService selfIndexService;

    /**
     * 检索。
     *
     * <p>{@code keyword} 为空时返回该 {@code kind} 下的全部条目，
     * 供前端 tab 首次进入时展示（不返回空列表，否则用户会以为功能坏了）。
     */
    @GetMapping
    public ApiResponse<List<SelfIndexItem>> search(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String kind,
            @RequestParam(defaultValue = "20") int limit) {

        int safeLimit = Math.min(Math.max(limit, 1), 100);
        String safeKind = normalizeKind(kind);

        if (keyword == null || keyword.isBlank()) {
            List<SelfIndexItem> all = selfIndexService.byKind(safeKind);
            return ApiResponse.ok(all.size() > safeLimit ? all.subList(0, safeLimit) : all);
        }
        return ApiResponse.ok(selfIndexService.search(keyword, safeKind, safeLimit));
    }

    /**
     * 按 code 取单条，供搜索结果点进详情。
     * 未命中返回空对象而非 404——前端卡片需要保持结构一致。
     */
    @GetMapping("/detail")
    public ApiResponse<SelfIndexItem> detail(@RequestParam String code) {
        return ApiResponse.ok(selfIndexService.get(code));
    }

    /** 索引规模，供运维与前端「共 N 条」展示 */
    @GetMapping("/meta")
    public ApiResponse<MetaVO> meta() {
        return ApiResponse.ok(new MetaVO(
                selfIndexService.size(),
                selfIndexService.byKind("EMOTION").size(),
                selfIndexService.byKind("DISTORTION").size(),
                selfIndexService.byKind("PRACTICE").size()
        ));
    }

    /**
     * 非法 kind 一律回落 EMOTION，不抛 400。
     * 理由：这只是一个浏览入口，用户不会因为拼错参数名就需要看到报错。
     */
    private String normalizeKind(String kind) {
        if (kind == null || kind.isBlank()) {
            return "EMOTION";
        }
        String k = kind.trim().toUpperCase();
        return switch (k) {
            case "EMOTION", "DISTORTION", "PRACTICE" -> k;
            default -> "EMOTION";
        };
    }

    public record MetaVO(int total, int emotion, int distortion, int practice) {
    }
}

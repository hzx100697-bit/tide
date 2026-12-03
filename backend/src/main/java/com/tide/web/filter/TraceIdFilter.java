package com.tide.web.filter;

import com.tide.common.result.TraceIdHolder;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

/**
 * TraceId 过滤器（5.1 节第 1 层，Servlet 最外层）。
 *
 * <p>早于 Spring MVC，此时还没有 DispatcherServlet，也拿不到 userId。
 * 它的唯一职责是给每个请求一个追踪号，并写入 MDC，
 * 让日志每一行都带 {@code %X{traceId}}，出问题时一键筛出全链路。
 *
 * <p><b>finally 中必须 clear()</b>，否则线程池复用会串号。
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class TraceIdFilter extends OncePerRequestFilter {

    private static final String HEADER = "X-Trace-Id";

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse resp, FilterChain chain)
            throws ServletException, IOException {
        String traceId = req.getHeader(HEADER);
        if (traceId == null || traceId.isBlank()) {
            traceId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        }
        try {
            TraceIdHolder.set(traceId);
            MDC.put("traceId", traceId);
            resp.setHeader(HEADER, traceId);
            chain.doFilter(req, resp);
        } finally {
            MDC.remove("traceId");
            TraceIdHolder.clear();
        }
    }
}

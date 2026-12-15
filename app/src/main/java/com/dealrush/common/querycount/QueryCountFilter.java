package com.dealrush.common.querycount;

import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

/** 요청당 SQL 실행 횟수를 Prometheus 지표(app_db_queries_per_request)로 남긴다. */
@Component
public class QueryCountFilter extends OncePerRequestFilter {

    private final MeterRegistry meterRegistry;

    public QueryCountFilter(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        QueryCounter.reset();
        try {
            chain.doFilter(request, response);
        } finally {
            Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
            String uri = pattern != null ? pattern.toString() : "UNKNOWN";
            DistributionSummary.builder("app.db.queries.per.request")
                    .description("SQL statements executed per HTTP request")
                    .tag("uri", uri)
                    .register(meterRegistry)
                    .record(QueryCounter.current());
            QueryCounter.clear();
        }
    }
}

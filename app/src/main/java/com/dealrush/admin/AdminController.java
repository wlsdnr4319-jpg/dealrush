package com.dealrush.admin;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 부하 테스트 준비/검증용 관리 API (운영 환경에서는 노출하지 않는다) */
@RestController
@RequestMapping("/api/admin")
public class AdminController {

    private final CouponAdminService couponAdminService;
    private final StringRedisTemplate redis;

    public AdminController(CouponAdminService couponAdminService, StringRedisTemplate redis) {
        this.couponAdminService = couponAdminService;
        this.redis = redis;
    }

    /** 캐시 스탬피드 실험용: 인기 상품 캐시를 비운다 */
    @PostMapping("/cache/popular-products/evict")
    public boolean evictPopularProducts() {
        return Boolean.TRUE.equals(redis.delete("cache:popular-products"));
    }

    @PostMapping("/coupon-events/{eventId}/reset")
    public CouponEventStats resetCouponEvent(@PathVariable Long eventId) {
        couponAdminService.reset(eventId);
        return couponAdminService.stats(eventId);
    }

    @GetMapping("/coupon-events/{eventId}/stats")
    public CouponEventStats couponEventStats(@PathVariable Long eventId) {
        return couponAdminService.stats(eventId);
    }
}

package com.dealrush.coupon;

import com.dealrush.common.BusinessException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * [v3 - 개선 2차] Redis Lua 스크립트로 "중복 확인 → 수량 확인 → 발급" 을 원자적으로 처리.
 *
 * - Redis 는 명령을 한 번에 하나씩 실행하고, Lua 스크립트는 중간에 다른 명령이 끼어들지 않는다.
 *   → 락 없이도 경쟁 조건이 생기지 않는다.
 * - 대부분의 요청(매진·중복)은 Redis 에서 끝나고 DB 에 닿지 않는다.
 *   DB 쓰기는 당첨된 1,000건뿐이다.
 * - DB 기록이 실패하면 Redis 에서도 되돌려(SREM) 두 저장소가 어긋나지 않게 한다.
 */
@Service
public class CouponIssueServiceV3 {

    private static final DefaultRedisScript<Long> ISSUE_SCRIPT = new DefaultRedisScript<>("""
            if redis.call('SISMEMBER', KEYS[1], ARGV[1]) == 1 then
                return 1
            end
            if redis.call('SCARD', KEYS[1]) >= tonumber(ARGV[2]) then
                return 2
            end
            redis.call('SADD', KEYS[1], ARGV[1])
            return 0
            """, Long.class);

    private final StringRedisTemplate redis;
    private final CouponEventRepository eventRepository;
    private final CouponIssueWriter couponIssueWriter;
    private final Map<Long, Integer> totalQuantityCache = new ConcurrentHashMap<>();

    public CouponIssueServiceV3(StringRedisTemplate redis, CouponEventRepository eventRepository,
                                CouponIssueWriter couponIssueWriter) {
        this.redis = redis;
        this.eventRepository = eventRepository;
        this.couponIssueWriter = couponIssueWriter;
    }

    public static String issuedKey(Long eventId) {
        return "coupon:" + eventId + ":issued";
    }

    public IssueResult issue(Long eventId, Long userId) {
        int totalQuantity = totalQuantityCache.computeIfAbsent(eventId, this::loadTotalQuantity);
        Long code = redis.execute(ISSUE_SCRIPT, List.of(issuedKey(eventId)),
                userId.toString(), String.valueOf(totalQuantity));

        IssueResult result = switch (code.intValue()) {
            case 0 -> IssueResult.SUCCESS;
            case 1 -> IssueResult.DUPLICATE;
            default -> IssueResult.SOLD_OUT;
        };
        if (result == IssueResult.SUCCESS) {
            try {
                couponIssueWriter.save(eventId, userId);
            } catch (RuntimeException e) {
                redis.opsForSet().remove(issuedKey(eventId), userId.toString()); // 보상 처리
                throw e;
            }
        }
        return result;
    }

    public void evictEventCache(Long eventId) {
        totalQuantityCache.remove(eventId);
    }

    private int loadTotalQuantity(Long eventId) {
        return eventRepository.findById(eventId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND", "이벤트가 없습니다"))
                .getTotalQuantity();
    }
}

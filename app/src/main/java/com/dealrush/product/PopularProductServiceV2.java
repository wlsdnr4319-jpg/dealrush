package com.dealrush.product;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * [v2 - 개선] 인기 상품 TOP 10 을 Redis 에 캐싱한다 (cache-aside + refresh-ahead).
 *
 * - 인기 상품은 1분 정도 늦게 반영돼도 문제없는 데이터 → 매 요청 집계할 이유가 없다.
 * - 스케줄러가 1분마다 미리 갱신하고 TTL 은 10분으로 길게 둔다. 평소 요청은 항상 캐시 적중.
 * - 캐시가 비어 있을 때(최초 기동, Redis 재시작) 동시에 몰린 요청이 모두 DB 로 가는
 *   캐시 스탬피드를 막기 위해, Redis 분산 락을 잡은 요청 하나만 DB 를 조회한다.
 */
@Service
public class PopularProductServiceV2 {

    static final String CACHE_KEY = "cache:popular-products";
    static final String LOCK_KEY = "lock:popular-products";
    private static final Duration LOCK_TTL = Duration.ofSeconds(5);
    private static final int MAX_WAIT_ATTEMPTS = 40;   // 50ms * 40 = 최대 2초 대기
    private static final DefaultRedisScript<Long> UNLOCK_SCRIPT = new DefaultRedisScript<>(
            "if redis.call('GET', KEYS[1]) == ARGV[1] then return redis.call('DEL', KEYS[1]) else return 0 end",
            Long.class);

    private static final Logger log = LoggerFactory.getLogger(PopularProductServiceV2.class);

    private final StringRedisTemplate redis;
    private final PopularProductQueryRepository queryRepository;
    private final JsonMapper jsonMapper;
    private final Duration ttl;
    private final Counter dbLoadCounter;

    public PopularProductServiceV2(StringRedisTemplate redis, PopularProductQueryRepository queryRepository,
                                   JsonMapper jsonMapper, @Value("${popular.cache.ttl}") Duration ttl,
                                   MeterRegistry meterRegistry) {
        this.redis = redis;
        this.queryRepository = queryRepository;
        this.jsonMapper = jsonMapper;
        this.ttl = ttl;
        this.dbLoadCounter = Counter.builder("app.popular.db.load")
                .description("인기 상품을 DB 에서 집계한 횟수")
                .register(meterRegistry);
    }

    public List<PopularProduct> getPopularProducts() {
        List<PopularProduct> cached = readCache();
        if (cached != null) {
            return cached;
        }
        return loadOnCacheMiss();
    }

    /** refresh-ahead: TTL 이 끝나기 전에 미리 갱신해 두어 평소에는 캐시 미스가 나지 않게 한다. */
    @Scheduled(fixedDelayString = "${popular.cache.refresh-interval-ms}")
    public void refresh() {
        String token = UUID.randomUUID().toString();
        if (!tryLock(token)) {
            return; // 다른 인스턴스가 갱신 중
        }
        try {
            loadAndCache();
        } catch (RuntimeException e) {
            log.warn("popular products refresh failed (기존 캐시 유지)", e);
        } finally {
            unlock(token);
        }
    }

    private List<PopularProduct> loadOnCacheMiss() {
        String token = UUID.randomUUID().toString();
        for (int attempt = 0; attempt < MAX_WAIT_ATTEMPTS; attempt++) {
            if (tryLock(token)) {
                try {
                    List<PopularProduct> cached = readCache(); // 락을 기다리는 사이 다른 요청이 채웠을 수 있다
                    return cached != null ? cached : loadAndCache();
                } finally {
                    unlock(token);
                }
            }
            sleep(50);
            List<PopularProduct> cached = readCache();
            if (cached != null) {
                return cached;
            }
        }
        // 락을 가진 요청이 오래 걸리면 마지막 수단으로 직접 조회
        return loadFromDb();
    }

    private List<PopularProduct> loadAndCache() {
        List<PopularProduct> products = loadFromDb();
        redis.opsForValue().set(CACHE_KEY, jsonMapper.writeValueAsString(products), ttl);
        return products;
    }

    private List<PopularProduct> loadFromDb() {
        dbLoadCounter.increment();
        LocalDateTime since = LocalDateTime.now().truncatedTo(ChronoUnit.HOURS).minusDays(PopularProductServiceV1.DAYS);
        return queryRepository.findTop(since, PopularProductServiceV1.LIMIT);
    }

    private List<PopularProduct> readCache() {
        String json = redis.opsForValue().get(CACHE_KEY);
        return json == null ? null : Arrays.asList(jsonMapper.readValue(json, PopularProduct[].class));
    }

    private boolean tryLock(String token) {
        return Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(LOCK_KEY, token, LOCK_TTL));
    }

    private void unlock(String token) {
        redis.execute(UNLOCK_SCRIPT, List.of(LOCK_KEY), token);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}

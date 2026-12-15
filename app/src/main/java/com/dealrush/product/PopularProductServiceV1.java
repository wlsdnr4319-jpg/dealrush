package com.dealrush.product;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import org.springframework.stereotype.Service;

/** [v1 - 문제 재현용] 메인 화면 인기 상품. 요청마다 주문 테이블을 집계한다. */
@Service
public class PopularProductServiceV1 {

    static final int DAYS = 7;
    static final int LIMIT = 10;

    private final PopularProductQueryRepository queryRepository;

    public PopularProductServiceV1(PopularProductQueryRepository queryRepository) {
        this.queryRepository = queryRepository;
    }

    public List<PopularProduct> getPopularProducts() {
        LocalDateTime since = LocalDateTime.now().truncatedTo(ChronoUnit.HOURS).minusDays(DAYS);
        return queryRepository.findTop(since, LIMIT);
    }
}

package com.dealrush.coupon;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Redis 에서 당첨이 확정된 요청만 DB 에 기록한다 (최대 발급 수량만큼만 호출됨). */
@Component
public class CouponIssueWriter {

    private final CouponEventRepository eventRepository;
    private final CouponIssueRepository issueRepository;

    public CouponIssueWriter(CouponEventRepository eventRepository, CouponIssueRepository issueRepository) {
        this.eventRepository = eventRepository;
        this.issueRepository = issueRepository;
    }

    @Transactional
    public void save(Long eventId, Long userId) {
        issueRepository.save(new CouponIssue(eventId, userId)); // UNIQUE(event_id, user_id) 가 최종 방어선
        eventRepository.increaseIssuedQuantity(eventId);
    }
}

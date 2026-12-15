package com.dealrush.coupon;

import com.dealrush.common.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * [v1 - 문제 재현용] 선착순 쿠폰 발급.
 * "읽고 → 검사하고 → 쓰기"가 원자적이지 않다.
 * - 동시에 들어온 요청이 같은 issued_quantity 를 읽고 모두 통과 → 수량 초과 발급
 * - 변경 감지(dirty checking)가 읽었던 값 + 1 로 덮어써서 issued_quantity 갱신 손실
 * - exists 검사도 동시에 통과하면 같은 사용자 중복 발급
 */
@Service
public class CouponIssueServiceV1 {

    private final CouponEventRepository eventRepository;
    private final CouponIssueRepository issueRepository;

    public CouponIssueServiceV1(CouponEventRepository eventRepository, CouponIssueRepository issueRepository) {
        this.eventRepository = eventRepository;
        this.issueRepository = issueRepository;
    }

    @Transactional
    public IssueResult issue(Long eventId, Long userId) {
        CouponEvent event = eventRepository.findById(eventId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND", "이벤트가 없습니다"));
        if (issueRepository.existsByEventIdAndUserId(eventId, userId)) {
            return IssueResult.DUPLICATE;
        }
        if (event.isSoldOut()) {
            return IssueResult.SOLD_OUT;
        }
        event.increaseIssuedQuantity();
        issueRepository.save(new CouponIssue(eventId, userId));
        return IssueResult.SUCCESS;
    }
}

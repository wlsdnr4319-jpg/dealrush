package com.dealrush.coupon;

import com.dealrush.common.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * [v2 - 개선 1차] 비관적 락(SELECT ... FOR UPDATE).
 * 정합성은 맞지만 모든 요청이 이벤트 행 하나의 락을 차례로 기다린다.
 * 락을 기다리는 동안에도 DB 커넥션을 붙잡고 있어 커넥션 풀이 금방 찬다.
 */
@Service
public class CouponIssueServiceV2 {

    private final CouponEventRepository eventRepository;
    private final CouponIssueRepository issueRepository;

    public CouponIssueServiceV2(CouponEventRepository eventRepository, CouponIssueRepository issueRepository) {
        this.eventRepository = eventRepository;
        this.issueRepository = issueRepository;
    }

    @Transactional
    public IssueResult issue(Long eventId, Long userId) {
        CouponEvent event = eventRepository.findByIdForUpdate(eventId)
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

package com.dealrush.admin;

import com.dealrush.common.BusinessException;
import com.dealrush.coupon.CouponEvent;
import com.dealrush.coupon.CouponEventRepository;
import com.dealrush.coupon.CouponIssueRepository;
import com.dealrush.coupon.CouponIssueServiceV3;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CouponAdminService {

    private final CouponEventRepository eventRepository;
    private final CouponIssueRepository issueRepository;
    private final CouponIssueServiceV3 couponIssueServiceV3;
    private final StringRedisTemplate redis;

    public CouponAdminService(CouponEventRepository eventRepository, CouponIssueRepository issueRepository,
                              CouponIssueServiceV3 couponIssueServiceV3, StringRedisTemplate redis) {
        this.eventRepository = eventRepository;
        this.issueRepository = issueRepository;
        this.couponIssueServiceV3 = couponIssueServiceV3;
        this.redis = redis;
    }

    @Transactional
    public void reset(Long eventId) {
        issueRepository.deleteByEventIdInBulk(eventId);
        eventRepository.resetIssuedQuantity(eventId);
        redis.delete(CouponIssueServiceV3.issuedKey(eventId));
        couponIssueServiceV3.evictEventCache(eventId);
    }

    @Transactional(readOnly = true)
    public CouponEventStats stats(Long eventId) {
        CouponEvent event = eventRepository.findById(eventId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "EVENT_NOT_FOUND", "이벤트가 없습니다"));
        long rows = issueRepository.countByEventId(eventId);
        long distinctUsers = issueRepository.countDistinctUserByEventId(eventId);
        return new CouponEventStats(eventId, event.getTotalQuantity(), event.getIssuedQuantity(), rows, distinctUsers,
                Math.max(0, rows - event.getTotalQuantity()), rows - distinctUsers);
    }
}

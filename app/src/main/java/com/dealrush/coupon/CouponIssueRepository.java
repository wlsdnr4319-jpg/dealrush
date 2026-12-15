package com.dealrush.coupon;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CouponIssueRepository extends JpaRepository<CouponIssue, Long> {

    boolean existsByEventIdAndUserId(Long eventId, Long userId);

    long countByEventId(Long eventId);

    @Query("select count(distinct i.userId) from CouponIssue i where i.eventId = :eventId")
    long countDistinctUserByEventId(@Param("eventId") Long eventId);

    @Modifying
    @Query("delete from CouponIssue i where i.eventId = :eventId")
    int deleteByEventIdInBulk(@Param("eventId") Long eventId);
}

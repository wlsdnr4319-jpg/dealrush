-- [문제 3] 선착순 쿠폰: 1인 1매를 애플리케이션 검사에만 맡기지 않고 DB 제약으로 최종 방어한다.
ALTER TABLE coupon_issue
    DROP INDEX idx_coupon_issue_event_user,
    ADD UNIQUE KEY uk_coupon_issue_event_user (event_id, user_id);

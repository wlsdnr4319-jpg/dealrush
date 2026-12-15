package com.dealrush.admin;

/**
 * 부하 테스트 후 정합성 검증용.
 * issuedQuantityColumn: coupon_event.issued_quantity 값
 * issuedRows: coupon_issue 실제 발급 행 수, distinctUsers: 발급받은 고유 사용자 수
 */
public record CouponEventStats(
        Long eventId,
        int totalQuantity,
        int issuedQuantityColumn,
        long issuedRows,
        long distinctUsers,
        long overIssued,
        long duplicatedIssues
) {
}

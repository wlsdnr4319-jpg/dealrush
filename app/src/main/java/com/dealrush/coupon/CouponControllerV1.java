package com.dealrush.coupon;

import com.dealrush.coupon.dto.CouponIssueRequest;
import com.dealrush.coupon.dto.CouponIssueResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/coupon-events")
public class CouponControllerV1 {

    private final CouponIssueServiceV1 couponIssueService;

    public CouponControllerV1(CouponIssueServiceV1 couponIssueService) {
        this.couponIssueService = couponIssueService;
    }

    @PostMapping("/{eventId}/issue")
    public CouponIssueResponse issue(@PathVariable Long eventId, @Valid @RequestBody CouponIssueRequest request) {
        return new CouponIssueResponse(couponIssueService.issue(eventId, request.userId()));
    }
}

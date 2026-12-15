package com.dealrush.coupon;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CouponEventRepository extends JpaRepository<CouponEvent, Long> {

    @Modifying
    @Query("update CouponEvent e set e.issuedQuantity = 0 where e.id = :id")
    int resetIssuedQuantity(@Param("id") Long id);
}

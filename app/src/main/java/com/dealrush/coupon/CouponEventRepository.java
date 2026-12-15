package com.dealrush.coupon;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CouponEventRepository extends JpaRepository<CouponEvent, Long> {

    /** [v2] SELECT ... FOR UPDATE — 이벤트 행에 배타 락을 걸어 발급 로직을 한 줄로 세운다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from CouponEvent e where e.id = :id")
    Optional<CouponEvent> findByIdForUpdate(@Param("id") Long id);

    /** [v3] 읽은 값으로 덮어쓰지 않고 DB 에서 원자적으로 +1 */
    @Modifying
    @Query("update CouponEvent e set e.issuedQuantity = e.issuedQuantity + 1 where e.id = :id")
    int increaseIssuedQuantity(@Param("id") Long id);

    @Modifying
    @Query("update CouponEvent e set e.issuedQuantity = 0 where e.id = :id")
    int resetIssuedQuantity(@Param("id") Long id);
}

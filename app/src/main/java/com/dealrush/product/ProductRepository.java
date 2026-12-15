package com.dealrush.product;

import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, Long> {

    /** [v1] 엔티티 + OFFSET 페이징. Page 반환이라 매 요청마다 COUNT 쿼리가 함께 나간다. */
    Page<Product> findByCategoryIdAndStatus(Long categoryId, ProductStatus status, Pageable pageable);

    @Query("select p from Product p join fetch p.category join fetch p.seller where p.id = :id")
    Optional<Product> findDetailById(@Param("id") Long id);

    @Query("select p.price from Product p where p.id = :id")
    Optional<Integer> findPriceById(@Param("id") Long id);

    /** 재고 차감을 UPDATE 한 번으로 처리해 갱신 손실을 막는다. 영향받은 행이 0이면 재고 부족. */
    @Modifying
    @Query("update Product p set p.stock = p.stock - :quantity where p.id = :id and p.stock >= :quantity")
    int decreaseStock(@Param("id") Long id, @Param("quantity") int quantity);

    @Modifying
    @Query("update Product p set p.stock = p.stock + :quantity where p.id = :id")
    int increaseStock(@Param("id") Long id, @Param("quantity") int quantity);
}

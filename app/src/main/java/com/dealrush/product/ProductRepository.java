package com.dealrush.product;

import com.dealrush.product.dto.ProductResponse;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, Long> {

    /** [v1] 엔티티 + OFFSET 페이징. Page 반환이라 매 요청마다 COUNT 쿼리가 함께 나간다. */
    Page<Product> findByCategoryIdAndStatus(Long categoryId, ProductStatus status, Pageable pageable);

    /**
     * [v2] 첫 페이지. 필요한 컬럼만 DTO 로 바로 조회하고(description 등 제외),
     * category·seller 는 JOIN 으로 한 번에 가져와 N+1 을 없앤다. COUNT 쿼리 없음.
     */
    @Query("""
            select new com.dealrush.product.dto.ProductResponse(p.id, p.name, p.price, c.name, s.name, p.createdAt)
            from Product p
            join p.category c
            join p.seller s
            where p.category.id = :categoryId and p.status = :status
            order by p.createdAt desc, p.id desc
            """)
    List<ProductResponse> findFirstPage(@Param("categoryId") Long categoryId, @Param("status") ProductStatus status,
                                        Limit limit);

    /** [v2] 다음 페이지. OFFSET 대신 마지막으로 본 (createdAt, id) 이후부터 인덱스를 바로 탐색한다. */
    @Query("""
            select new com.dealrush.product.dto.ProductResponse(p.id, p.name, p.price, c.name, s.name, p.createdAt)
            from Product p
            join p.category c
            join p.seller s
            where p.category.id = :categoryId and p.status = :status
              and (p.createdAt < :createdAt or (p.createdAt = :createdAt and p.id < :id))
            order by p.createdAt desc, p.id desc
            """)
    List<ProductResponse> findNextPage(@Param("categoryId") Long categoryId, @Param("status") ProductStatus status,
                                       @Param("createdAt") LocalDateTime createdAt, @Param("id") Long id, Limit limit);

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

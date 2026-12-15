package com.dealrush.product;

import com.dealrush.product.dto.ProductPageResponse;
import com.dealrush.product.dto.ProductResponse;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * [v1 - 문제 재현용] 카테고리별 최신 상품 목록.
 * - OFFSET 페이징 + 매 요청 COUNT(*)
 * - 엔티티 조회 후 LAZY 연관관계(seller, category)를 꺼내면서 N+1 발생
 * - 인덱스가 없으면 1M 행 풀스캔 + filesort
 */
@Service
public class ProductListServiceV1 {

    private final ProductRepository productRepository;

    public ProductListServiceV1(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Transactional(readOnly = true)
    public ProductPageResponse getProducts(Long categoryId, int page, int size) {
        PageRequest pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Product> result = productRepository.findByCategoryIdAndStatus(categoryId, ProductStatus.ON_SALE, pageable);

        List<ProductResponse> content = result.getContent().stream()
                .map(p -> new ProductResponse(
                        p.getId(),
                        p.getName(),
                        p.getPrice(),
                        p.getCategory().getName(),   // LAZY 로딩 → 추가 SELECT
                        p.getSeller().getName(),     // 상품마다 판매자가 달라 최대 size 번 추가 SELECT
                        p.getCreatedAt()))
                .toList();

        return new ProductPageResponse(content, page, size, result.getTotalElements(), result.getTotalPages());
    }
}

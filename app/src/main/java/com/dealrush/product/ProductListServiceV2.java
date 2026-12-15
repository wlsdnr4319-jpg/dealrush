package com.dealrush.product;

import com.dealrush.product.dto.ProductResponse;
import com.dealrush.product.dto.ProductSliceResponse;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * [v2 - 개선] 카테고리별 최신 상품 목록.
 * 1) 인덱스 (category_id, status, created_at) 역순 스캔으로 filesort 제거
 * 2) DTO 프로젝션 + JOIN 으로 쿼리 1번 (N+1 제거, 불필요한 description 컬럼 제외)
 * 3) 커서 페이징으로 OFFSET 비용과 매 요청 COUNT(*) 제거
 */
@Service
public class ProductListServiceV2 {

    private final ProductRepository productRepository;

    public ProductListServiceV2(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Transactional(readOnly = true)
    public ProductSliceResponse getProducts(Long categoryId, String cursor, int size) {
        // 한 건 더 읽어서 다음 페이지가 있는지 판단한다
        Limit limit = Limit.of(size + 1);
        List<ProductResponse> rows = (cursor == null || cursor.isBlank())
                ? productRepository.findFirstPage(categoryId, ProductStatus.ON_SALE, limit)
                : nextPage(categoryId, ProductCursor.decode(cursor), limit);

        boolean hasNext = rows.size() > size;
        List<ProductResponse> content = hasNext ? rows.subList(0, size) : rows;
        String nextCursor = null;
        if (hasNext) {
            ProductResponse last = content.get(content.size() - 1);
            nextCursor = new ProductCursor(last.createdAt(), last.id()).encode();
        }
        return new ProductSliceResponse(content, hasNext, nextCursor);
    }

    private List<ProductResponse> nextPage(Long categoryId, ProductCursor cursor, Limit limit) {
        return productRepository.findNextPage(categoryId, ProductStatus.ON_SALE, cursor.createdAt(), cursor.id(), limit);
    }
}

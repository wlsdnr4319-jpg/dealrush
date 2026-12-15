package com.dealrush.product;

import com.dealrush.common.BusinessException;
import com.dealrush.product.dto.ProductDetailResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 상품 상세. PK 조회 1회(fetch join)로 끝나는 가벼운 API — 장애 전파 실험의 "대조군"으로 쓴다. */
@Service
public class ProductDetailService {

    private final ProductRepository productRepository;

    public ProductDetailService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    @Transactional(readOnly = true)
    public ProductDetailResponse getProduct(Long id) {
        Product p = productRepository.findDetailById(id)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "PRODUCT_NOT_FOUND", "상품이 없습니다"));
        return new ProductDetailResponse(p.getId(), p.getName(), p.getPrice(), p.getStock(), p.getStatus().name(),
                p.getDescription(), p.getCategory().getName(), p.getSeller().getName(), p.getSeller().getGrade(),
                p.getCreatedAt());
    }
}

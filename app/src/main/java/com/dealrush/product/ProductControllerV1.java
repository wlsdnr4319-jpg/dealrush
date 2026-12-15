package com.dealrush.product;

import com.dealrush.product.dto.ProductPageResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import com.dealrush.product.dto.ProductDetailResponse;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/products")
public class ProductControllerV1 {

    private final ProductListServiceV1 productListService;
    private final PopularProductServiceV1 popularProductService;
    private final ProductDetailService productDetailService;

    public ProductControllerV1(ProductListServiceV1 productListService, PopularProductServiceV1 popularProductService,
                               ProductDetailService productDetailService) {
        this.productListService = productListService;
        this.popularProductService = popularProductService;
        this.productDetailService = productDetailService;
    }

    @GetMapping
    public ProductPageResponse getProducts(@RequestParam Long categoryId,
                                           @RequestParam(defaultValue = "0") @Min(0) int page,
                                           @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return productListService.getProducts(categoryId, page, size);
    }

    @GetMapping("/{id}")
    public ProductDetailResponse getProduct(@PathVariable Long id) {
        return productDetailService.getProduct(id);
    }

    @GetMapping("/popular")
    public List<PopularProduct> getPopularProducts() {
        return popularProductService.getPopularProducts();
    }
}

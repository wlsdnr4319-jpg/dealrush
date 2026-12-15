package com.dealrush.product;

import com.dealrush.product.dto.ProductSliceResponse;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v2/products")
public class ProductControllerV2 {

    private final ProductListServiceV2 productListService;
    private final PopularProductServiceV2 popularProductService;

    public ProductControllerV2(ProductListServiceV2 productListService, PopularProductServiceV2 popularProductService) {
        this.productListService = productListService;
        this.popularProductService = popularProductService;
    }

    @GetMapping("/popular")
    public List<PopularProduct> getPopularProducts() {
        return popularProductService.getPopularProducts();
    }

    @GetMapping
    public ProductSliceResponse getProducts(@RequestParam Long categoryId,
                                            @RequestParam(required = false) String cursor,
                                            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size) {
        return productListService.getProducts(categoryId, cursor, size);
    }
}

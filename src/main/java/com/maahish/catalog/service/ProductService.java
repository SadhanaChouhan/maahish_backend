package com.maahish.catalog.service;

import com.maahish.catalog.dto.response.HomeResponse;
import com.maahish.common.dto.response.PageResponse;
import com.maahish.catalog.dto.response.ProductDetailResponse;
import com.maahish.catalog.dto.request.ProductRequest;
import com.maahish.catalog.enums.ProductStatus;
import com.maahish.catalog.dto.response.ProductSummaryResponse;
import com.maahish.catalog.dto.request.ReviewRequest;
import com.maahish.catalog.dto.response.AdminReviewResponse;
import com.maahish.common.dto.response.FileUploadResponse;
import com.maahish.seller.entity.Seller;
import org.springframework.web.multipart.MultipartFile;



import java.math.BigDecimal;

public interface ProductService {

    HomeResponse getHomePage();

    PageResponse<ProductSummaryResponse> searchProducts(
            String keyword,
            Long categoryId,
            Long fabricTypeId,
            String color,
            String occasion,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            String sortBy,
            String sortDir,
            int page,
            int size
    );

    ProductDetailResponse getProductBySlug(String slug);

    ProductDetailResponse getProductById(Long id);

    ProductDetailResponse getCustomerProductById(Long id);

    void addReview(Long productId, Long userId, ReviewRequest request);

    FileUploadResponse uploadReviewPhoto(Long productId, Long userId, MultipartFile file);

    PageResponse<AdminReviewResponse> listReviewsForAdmin(boolean approved, int page, int size);

    void setReviewApproval(Long reviewId, boolean approved);

    void deleteReview(Long reviewId);

    void adminRemoveProduct(Long id);

    PageResponse<ProductSummaryResponse> adminSearchProducts(
            String keyword, Long categoryId, ProductStatus status, String sortBy, String sortDir, int page, int size);

    ProductDetailResponse createProductForSeller(Seller seller, ProductRequest request);

    ProductDetailResponse updateProductForSeller(Seller seller, Long productId, ProductRequest request);

    void deleteProductForSeller(Seller seller, Long productId);

    ProductDetailResponse setVariantActive(Long productId, Long variantId, boolean active);
}

package com.maahish.catalog.service;

import com.maahish.common.exception.BadRequestException;
import com.maahish.catalog.entity.Category;
import com.maahish.catalog.entity.FabricType;
import com.maahish.catalog.repository.CategoryRepository;
import com.maahish.catalog.repository.FabricTypeRepository;
import com.maahish.infrastructure.storage.service.CloudinaryService;
import com.maahish.common.util.CodeGenerator;
import com.maahish.common.exception.ForbiddenException;
import com.maahish.catalog.dto.response.HomeResponse;
import com.maahish.common.util.PageMapper;
import com.maahish.common.dto.response.PageResponse;
import com.maahish.common.util.PaginationUtil;
import com.maahish.catalog.entity.Product;
import com.maahish.catalog.dto.response.ProductDetailResponse;
import com.maahish.catalog.entity.ProductImage;
import com.maahish.catalog.mapper.ProductMapper;
import com.maahish.catalog.repository.ProductRepository;
import com.maahish.catalog.dto.request.ProductRequest;
import com.maahish.catalog.dto.response.ProductSellerDisplayResponse;
import com.maahish.catalog.enums.ProductStatus;
import com.maahish.catalog.dto.response.ProductSummaryResponse;
import com.maahish.common.exception.ResourceNotFoundException;
import com.maahish.catalog.entity.Review;
import com.maahish.catalog.repository.ReviewRepository;
import com.maahish.catalog.dto.request.ReviewRequest;
import com.maahish.catalog.dto.response.AdminReviewResponse;
import com.maahish.catalog.dto.response.ReviewResponse;
import com.maahish.common.dto.response.FileUploadResponse;
import com.maahish.seller.entity.Seller;
import com.maahish.seller.mapper.SellerMapper;
import com.maahish.common.util.SlugUtil;
import com.maahish.common.security.ShoppingAccessValidator;
import com.maahish.order.repository.OrderItemRepository;
import com.maahish.user.entity.User;
import com.maahish.user.repository.UserRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProductServiceImpl implements ProductService {

    private final ProductRepository productRepository;
    private final CategoryRepository categoryRepository;
    private final FabricTypeRepository fabricTypeRepository;
    private final ReviewRepository reviewRepository;
    private final UserRepository userRepository;
    private final ProductMapper productMapper;
    private final CategoryService categoryService;
    private final FabricTypeService fabricTypeService;
    private final CloudinaryService cloudinaryService;
    private final SellerMapper sellerMapper;
    private final ShoppingAccessValidator shoppingAccessValidator;
    private final OrderItemRepository orderItemRepository;
    private final ProductVariantService productVariantService;

    @Override
    @Transactional(readOnly = true)
    public HomeResponse getHomePage() {
        Pageable pageable = PaginationUtil.createPageable(0, 20, "createdAt", "desc");
        List<ProductSummaryResponse> latest = productRepository
                .findByStatusAndLatestArrivalTrueOrderByCreatedAtDesc(ProductStatus.ACTIVE, pageable)
                .map(productMapper::toSummary)
                .getContent();

        List<ProductSummaryResponse> bestSellers = productRepository
                .findByStatusAndBestSellerTrueOrderByRatingDescCreatedAtDesc(ProductStatus.ACTIVE, pageable)
                .map(productMapper::toSummary)
                .getContent();

        return HomeResponse.builder()
                .tagline("Handwoven Heritage from the Banks of the Narmada")
                .brandStory("""
                        Maahish celebrates the timeless art of Maheshwari weaving from Madhya Pradesh. \
                        Each saree is handcrafted by skilled artisans using authentic cotton-silk blends, \
                        featuring distinctive zari borders and reversible pallus passed down through generations.""")
                .heritageYears(250)
                .artisanPartners(48)
                .trustBadges(List.of(
                        "100% Handloom Authentic",
                        "Artisan Direct Sourcing",
                        "Secure Razorpay Checkout",
                        "Pan-India Insured Delivery"
                ))
                .categories(categoryService.getActiveCategories())
                .latestArrivals(latest)
                .bestSellers(bestSellers)
                .fabricTypes(fabricTypeService.getActiveFabricTypes())
                .occasions(List.of("Wedding", "Festival", "Office", "Casual", "Party"))
                .colors(List.of("Red", "Green", "Blue", "Gold", "Maroon", "Pink", "White"))
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ProductSummaryResponse> searchProducts(
            String keyword, Long categoryId, Long fabricTypeId, String color, String occasion,
            BigDecimal minPrice, BigDecimal maxPrice, String sortBy, String sortDir, int page, int size) {
        if (minPrice != null && minPrice.signum() < 0) {
            throw new BadRequestException("Minimum price cannot be negative");
        }
        if (maxPrice != null && maxPrice.signum() < 0) {
            throw new BadRequestException("Maximum price cannot be negative");
        }

        Pageable pageable = PaginationUtil.createPageable(page, size, sortBy, sortDir);
        Page<Product> result = productRepository.searchProducts(
                keyword, categoryId, fabricTypeId, color, occasion, minPrice, maxPrice, sortBy, sortDir, pageable);
        return PageMapper.toPageResponse(result, productMapper::toSummary);
    }

    @Override
    @Transactional(readOnly = true)
    public ProductDetailResponse getProductBySlug(String slug) {
        Product product = productRepository.findBySlug(slug)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        assertVisibleToCustomers(product);
        return buildProductDetail(product);
    }

    @Override
    @Transactional(readOnly = true)
    public ProductDetailResponse getProductById(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        return buildProductDetail(product);
    }

    @Override
    @Transactional(readOnly = true)
    public ProductDetailResponse getCustomerProductById(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        assertVisibleToCustomers(product);
        return buildProductDetail(product);
    }

    @Override
    @Transactional
    public void addReview(Long productId, Long userId, ReviewRequest request) {
        shoppingAccessValidator.requireCustomer(userId);

        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        assertVisibleToCustomers(product);

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));

        assertEligibleToReview(product, user);

        Review review = Review.builder()
                .product(product)
                .user(user)
                .rating(request.getRating())
                .comment(request.getComment())
                .photoUrl(request.getPhotoUrl())
                .approved(false)
                .build();
        reviewRepository.save(review);
    }

    @Override
    @Transactional(readOnly = true)
    public FileUploadResponse uploadReviewPhoto(Long productId, Long userId, MultipartFile file) {
        Product product = loadVisibleProduct(productId);
        User user = loadCustomer(userId);
        assertEligibleToReview(product, user);
        return cloudinaryService.uploadReviewPhoto(file);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<AdminReviewResponse> listReviewsForAdmin(boolean approved, int page, int size) {
        Pageable pageable = PaginationUtil.createPageable(page, size, "createdAt", approved ? "desc" : "asc");
        Page<Review> result = reviewRepository.findByApproved(approved, pageable);
        return PageMapper.toPageResponse(result, this::toAdminReview);
    }

    @Override
    @Transactional
    public void setReviewApproval(Long reviewId, boolean approved) {
        Review review = reviewRepository.findById(reviewId)
                .orElseThrow(() -> new ResourceNotFoundException("Review not found"));
        if (Boolean.valueOf(approved).equals(review.getApproved())) {
            return;
        }
        review.setApproved(approved);
        reviewRepository.saveAndFlush(review);
        updateProductRating(review.getProduct());
    }

    @Override
    @Transactional
    public void deleteReview(Long reviewId) {
        Review review = reviewRepository.findById(reviewId)
                .orElseThrow(() -> new ResourceNotFoundException("Review not found"));
        Product product = review.getProduct();
        reviewRepository.delete(review);
        reviewRepository.flush();
        updateProductRating(product);
    }

    @Override
    @Transactional
    public ProductDetailResponse createProductForSeller(Seller seller, ProductRequest request) {
        Product product = new Product();
        String productCode = CodeGenerator.generateProductCode();
        log.info("productCode on product create from seller {} ", productCode);
        product.setProductCode(productCode);
        product.setSlug(generateUniqueSlug(request.getName()));
        product.setSeller(seller);
        product.setBrand(seller.getBusinessName());
        product.setStatus(ProductStatus.ACTIVE);
        mapSellerProductRequest(product, request);
        product.setSellingPrice(calculateSellingPrice(request.getPrice(), request.getDiscount()));
        product = productRepository.save(product);
        return buildProductDetail(product);
    }

    @Override
    @Transactional
    public ProductDetailResponse updateProductForSeller(Seller seller, Long id, ProductRequest request) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        if (product.getSeller() == null || !product.getSeller().getId().equals(seller.getId())) {
            throw new ForbiddenException("You do not own this product");
        }
        mapSellerProductRequest(product, request);
        product.setSellingPrice(calculateSellingPrice(request.getPrice(), request.getDiscount()));
        product.setBrand(seller.getBusinessName());
        product = productRepository.save(product);
        return buildProductDetail(product);
    }

    @Override
    @Transactional
    public void adminRemoveProduct(Long id) {
        Product product = productRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        deleteCloudinaryImages(product.getImages());
        product.setStatus(ProductStatus.DISCONTINUED);
        productRepository.save(product);
    }

    @Override
    @Transactional
    public ProductDetailResponse setVariantActive(Long productId, Long variantId, boolean active) {
        Product product = productVariantService.setVariantActive(productId, variantId, active);
        return buildProductDetail(product);
    }

    @Override
    @Transactional
    public void deleteProductForSeller(Seller seller, Long productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        if (product.getSeller() == null || !product.getSeller().getId().equals(seller.getId())) {
            throw new ForbiddenException("You do not own this product");
        }
        deleteCloudinaryImages(product.getImages());
        product.setStatus(ProductStatus.DISCONTINUED);
        productRepository.save(product);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ProductSummaryResponse> adminSearchProducts(
            String keyword, Long categoryId, ProductStatus status,
            String sortBy, String sortDir, int page, int size) {
        Pageable pageable = PaginationUtil.createPageable(page, size, sortBy, sortDir);
        Page<Product> result = productRepository.adminSearchProducts(
                keyword, categoryId, status, sortBy, sortDir, pageable);
        return PageMapper.toPageResponse(result, this::toSummaryWithSeller);
    }

    private ProductSummaryResponse toSummaryWithSeller(Product product) {
        ProductSummaryResponse summary = productMapper.toSummary(product);
        if (product.getSeller() != null) {
            summary.setSeller(sellerMapper.toSummary(product.getSeller()));
        }
        return summary;
    }

    private void assertVisibleToCustomers(Product product) {
        if (product.getStatus() == ProductStatus.INACTIVE
                || product.getStatus() == ProductStatus.DISCONTINUED) {
            throw new ResourceNotFoundException("Product not found");
        }
    }

    private ProductDetailResponse buildProductDetail(Product product) {
        ProductDetailResponse detail = productMapper.toDetail(product);
        Long categoryId = product.getCategory() != null ? product.getCategory().getId() : null;
        List<Product> related = productRepository.findRelatedProducts(product.getId(), categoryId, 8);
        detail.setRelatedProducts(productMapper.toSummaryList(related));
        detail.setCompleteTheLook(productMapper.toSummaryList(related.stream().limit(4).toList()));

        Pageable reviewPage = PaginationUtil.createPageable(0, 10, "createdAt", "desc");
        List<ReviewResponse> reviews = reviewRepository
                .findByProductAndApprovedTrueOrderByCreatedAtDesc(product, reviewPage)
                .map(productMapper::toReviewResponse)
                .getContent();
        detail.setReviews(reviews);
        if (product.getSeller() != null) {
            Seller seller = product.getSeller();
            detail.setSeller(ProductSellerDisplayResponse.builder()
                    .businessName(seller.getBusinessName())
                    .ownerName(seller.getOwnerName())
                    .city(seller.getCity())
                    .state(seller.getState())
                    .businessLogoUrl(seller.getBusinessLogoUrl())
                    .platformOwned(seller.getPlatformOwned())
                    .build());
        }
        return detail;
    }

    private Product mapSellerProductRequest(Product product, ProductRequest request) {
        mapRequestToEntity(product, request);
        product.setBestSeller(Boolean.TRUE.equals(request.getBestSeller()));
        product.setLatestArrival(Boolean.TRUE.equals(request.getLatestArrival()));
        return product;
    }

    private Product mapRequestToEntity(Product product, ProductRequest request) {
        product.setName(request.getName());
        product.setDescription(request.getDescription());
        product.setPrice(request.getPrice());
        product.setDiscount(request.getDiscount() != null ? request.getDiscount() : BigDecimal.ZERO);
        product.setStock(request.getStock());
        product.setColor(request.getColor());
        product.setOccasion(request.getOccasion());
        product.setVideoUrl(request.getVideoUrl());
        product.setImage360Url(request.getImage360Url());
        if (request.getBestSeller() != null) product.setBestSeller(request.getBestSeller());
        if (request.getLatestArrival() != null) product.setLatestArrival(request.getLatestArrival());

        if (request.getCategoryId() != null) {
            Category category = categoryRepository.findById(request.getCategoryId())
                    .orElseThrow(() -> new ResourceNotFoundException("Category not found"));
            product.setCategory(category);
        }

        if (request.getFabricTypeId() != null) {
            FabricType fabricType = fabricTypeRepository.findById(request.getFabricTypeId())
                    .orElseThrow(() -> new ResourceNotFoundException("Fabric type not found"));
            product.setFabricType(fabricType);
        } else {
            product.setFabricType(null);
        }

        productVariantService.applyCatalogUpdate(product, request);
        return product;
    }

    private void deleteCloudinaryImages(List<ProductImage> images) {
        for (ProductImage image : images) {
            cloudinaryService.deleteImage(image.getImagePublicId());
        }
    }

    private Product loadVisibleProduct(Long productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new ResourceNotFoundException("Product not found"));
        assertVisibleToCustomers(product);
        return product;
    }

    private User loadCustomer(Long userId) {
        shoppingAccessValidator.requireCustomer(userId);
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found"));
    }

    private void assertEligibleToReview(Product product, User user) {
        if (reviewRepository.existsByProductAndUser(product, user)) {
            throw new BadRequestException("You have already reviewed this product");
        }
        if (!orderItemRepository.existsDeliveredPurchaseByUserAndProduct(user.getId(), product.getId())) {
            throw new BadRequestException(
                    "You can only review products from delivered orders in your account");
        }
    }

    private AdminReviewResponse toAdminReview(Review review) {
        return AdminReviewResponse.builder()
                .id(review.getId())
                .productId(review.getProduct().getId())
                .productName(review.getProduct().getName())
                .rating(review.getRating())
                .comment(review.getComment())
                .photoUrl(review.getPhotoUrl())
                .userName(review.getUser() != null ? review.getUser().getName() : null)
                .approved(Boolean.TRUE.equals(review.getApproved()))
                .createdAt(review.getCreatedAt())
                .build();
    }

    private void updateProductRating(Product product) {
        ReviewRepository.ApprovedRatingSummary stats = reviewRepository.summarizeApproved(product.getId());
        long count = stats == null || stats.getReviewCount() == null ? 0 : stats.getReviewCount();
        if (count == 0) {
            product.setRating(BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
            product.setReviewCount(0);
        } else {
            double average = stats.getAverageRating() == null ? 0 : stats.getAverageRating();
            product.setRating(BigDecimal.valueOf(average).setScale(2, RoundingMode.HALF_UP));
            product.setReviewCount(Math.toIntExact(count));
        }
        productRepository.save(product);
    }

    private BigDecimal calculateSellingPrice(BigDecimal price, BigDecimal discount) {
        if (discount == null || discount.compareTo(BigDecimal.ZERO) == 0) {
            return price;
        }
        BigDecimal discountAmount = price.multiply(discount).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        return price.subtract(discountAmount);
    }

    private String generateUniqueSlug(String name) {
        String base = SlugUtil.toSlug(name);
        String slug = base;
        int counter = 1;
        while (productRepository.existsBySlug(slug)) {
            slug = base + "-" + counter++;
        }
        return slug;
    }
}

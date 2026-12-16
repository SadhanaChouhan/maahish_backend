package com.maahish.catalog.repository;

import com.maahish.catalog.entity.Product;
import com.maahish.catalog.entity.Review;
import com.maahish.user.entity.User;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface ReviewRepository extends JpaRepository<Review, Long> {

    Page<Review> findByProductAndApprovedTrueOrderByCreatedAtDesc(Product product, Pageable pageable);

    Page<Review> findByApproved(boolean approved, Pageable pageable);

    boolean existsByProductAndUser(Product product, User user);

    void deleteByUser(User user);

    @Query("""
            select avg(r.rating) as averageRating, count(r.id) as reviewCount
            from Review r
            where r.product.id = :productId and r.approved = true
            """)
    ApprovedRatingSummary summarizeApproved(@Param("productId") Long productId);

    interface ApprovedRatingSummary {
        Double getAverageRating();
        Long getReviewCount();
    }
}

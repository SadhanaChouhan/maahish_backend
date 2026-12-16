package com.maahish.catalog.dto.response;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class AdminReviewResponse {

    private Long id;
    private Long productId;
    private String productName;
    private Integer rating;
    private String comment;
    private String photoUrl;
    private String userName;
    private boolean approved;
    private LocalDateTime createdAt;
}

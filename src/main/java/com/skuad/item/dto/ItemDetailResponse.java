package com.skuad.item.dto;

import java.time.OffsetDateTime;
import java.time.ZoneId;

import com.skuad.item.domain.Item;
import com.skuad.item.domain.ItemUnit;

/** 부품 상세 (IT-API-01 등록 응답, IT-API-03 상세 응답, FR-IT-04). */
public record ItemDetailResponse(
        String sku,
        String name,
        String category,
        ItemUnit unit,
        int unitPrice,
        int defaultSafetyStock,
        String description,
        boolean active,
        long version,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    public static ItemDetailResponse from(Item item) {
        return new ItemDetailResponse(
                item.getSku(),
                item.getName(),
                item.getCategory(),
                item.getUnit(),
                item.getUnitPrice(),
                item.getSafetyStock(),
                item.getDescription(),
                item.isActive(),
                item.getVersion(),
                item.getCreatedAt().atZone(SEOUL).toOffsetDateTime(),
                item.getUpdatedAt().atZone(SEOUL).toOffsetDateTime()
        );
    }
}

package com.skuad.item.dto;

import java.time.OffsetDateTime;
import java.time.ZoneId;

import com.skuad.item.domain.Item;
import com.skuad.item.domain.ItemUnit;

/** 부품 목록의 한 줄 (IT-API-02, FR-IT-03). 상세에만 있는 description·version은 없다. */
public record ItemListItemResponse(
        String sku,
        String name,
        String category,
        ItemUnit unit,
        int unitPrice,
        int defaultSafetyStock,
        boolean active,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    public static ItemListItemResponse from(Item item) {
        return new ItemListItemResponse(
                item.getSku(),
                item.getName(),
                item.getCategory(),
                item.getUnit(),
                item.getUnitPrice(),
                item.getSafetyStock(),
                item.isActive(),
                item.getCreatedAt().atZone(SEOUL).toOffsetDateTime(),
                item.getUpdatedAt().atZone(SEOUL).toOffsetDateTime());
    }
}

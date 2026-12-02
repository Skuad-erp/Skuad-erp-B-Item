package com.skuad.item.dto;

import java.time.OffsetDateTime;
import java.time.ZoneId;

import com.skuad.item.domain.Item;
import com.skuad.item.domain.ItemUnit;

public record InternalItemResponse(
        String sku,
        String name,
        String category,
        ItemUnit unit,
        int unitPrice,
        int defaultSafetyStock,
        boolean active,
        OffsetDateTime updatedAt
) {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    public static InternalItemResponse from(Item item) {
        return new InternalItemResponse(
                item.getSku(),
                item.getName(),
                item.getCategory(),
                item.getUnit(),
                item.getUnitPrice(),
                item.getSafetyStock(),
                item.isActive(),
                item.getUpdatedAt().atZone(SEOUL).toOffsetDateTime()
        );
    }
}

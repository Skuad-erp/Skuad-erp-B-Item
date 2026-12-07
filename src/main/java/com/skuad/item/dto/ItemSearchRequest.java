package com.skuad.item.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// Compact Constructor
public record ItemSearchRequest(
        @Size(max = 100, message = "100자 이하로 입력해 주세요.")
        String keyword,

        @Size(max = 50, message = "50자 이하로 입력해 주세요.")
        String category,

        @Pattern(
                regexp = "ACTIVE|INACTIVE|ALL",
                message = "ACTIVE, INACTIVE, ALL 중 하나여야 합니다."
        )
        String status,

        @Pattern(
                regexp = "name|sku|category|unit|defaultSafetyStock|active|createdAt|updatedAt",
                message = "name, sku, category, unit, defaultSafetyStock, active, createdAt, updatedAt 중 하나여야 합니다."
        )
        String sort,

        @Pattern(regexp = "asc|desc", message = "asc, desc 중 하나여야 합니다.")
        String direction,

        @Min(value = 1, message = "1 이상이어야 합니다.")
        Integer page,

        @Pattern(regexp = "10|20|50", message = "10, 20, 50 중 하나여야 합니다.")
        String size
) {
    public ItemSearchRequest {
        keyword = deleteBlank(keyword);
        category = deleteBlank(category);
        status = defaultValueIfBlank(status, "ACTIVE");
        sort = defaultValueIfBlank(sort, "name");
        direction = defaultValueIfBlank(direction, "asc");
        page = (page == null) ? 1 : page;
        size = defaultValueIfBlank(size, "20");
    }

    private static String deleteBlank(String value) {
        // null check to use strip()
        return (value == null || value.isBlank()) ? null : value.strip();
    }

    private static String defaultValueIfBlank(String value, String defaultValue) {
        String stripped = deleteBlank(value);
        return (stripped == null) ? defaultValue : stripped;
    }
}

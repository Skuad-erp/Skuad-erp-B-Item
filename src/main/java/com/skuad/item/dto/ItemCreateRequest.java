package com.skuad.item.dto;

import java.util.Locale;

import com.skuad.item.domain.Item;
import com.skuad.item.domain.ItemUnit;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 부품 등록 요청 (IT-API-01, FR-IT-01·02).
 * 값 정리(앞뒤 공백 제거, SKU 대문자)를 먼저 하고, 정리된 값으로 검증한다.
 */
public record ItemCreateRequest(
        @NotBlank(message = "필수 값입니다.")
        @Pattern(regexp = "[A-Z0-9-]{1,50}", message = "영문 대문자·숫자·하이픈 1~50자로 입력해 주세요.")
        String sku,

        @NotBlank(message = "필수 값입니다.")
        @Size(max = 100, message = "100자 이하로 입력해 주세요.")
        String name,

        @NotBlank(message = "필수 값입니다.")
        @Size(max = 50, message = "50자 이하로 입력해 주세요.")
        String category,

        @NotBlank(message = "필수 값입니다.")
        @Pattern(regexp = "EA|SET|L|BOX", message = "EA, SET, L, BOX 중 하나여야 합니다.")
        String unit,

        @NotNull(message = "필수 값입니다.")
        @PositiveOrZero(message = "0 이상이어야 합니다.")
        Integer unitPrice,

        @NotNull(message = "필수 값입니다.")
        @PositiveOrZero(message = "0 이상이어야 합니다.")
        Integer defaultSafetyStock,

        @Size(max = 500, message = "500자 이하로 입력해 주세요.")
        String description
) {
    /** compact 생성자: JSON이 이 record로 바뀌는 순간 실행된다. 검증(@Valid)은 이 다음에 돈다. */
    public ItemCreateRequest {
        sku = (sku == null) ? null : sku.strip().toUpperCase(Locale.ROOT);
        name = strip(name);
        category = strip(category);
        unit = strip(unit);
        description = (description == null || description.isBlank()) ? null : description.strip();
    }

    /** 검증을 통과한 요청으로 신규 부품을 만든다. */
    public Item toEntity() {
        return Item.create(sku, name, category, ItemUnit.valueOf(unit),
                unitPrice, defaultSafetyStock, description);
    }

    private static String strip(String value) {
        return (value == null) ? null : value.strip();
    }
}

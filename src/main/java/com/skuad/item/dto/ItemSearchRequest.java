package com.skuad.item.dto;

import java.util.Map;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/**
 * 부품 목록 검색 조건 (IT-API-02, FR-IT-03, COM-03).
 * 쿼리 파라미터를 이 record 하나로 받는다. 값 정리·기본값은 compact 생성자에서, 검증은 그다음 @Valid가 한다.
 */
public record ItemSearchRequest(
        @Size(max = 100, message = "100자 이하로 입력해 주세요.")
        String keyword,

        @Size(max = 50, message = "50자 이하로 입력해 주세요.")
        String category,

        @Pattern(regexp = "ACTIVE|INACTIVE|ALL", message = "ACTIVE, INACTIVE, ALL 중 하나여야 합니다.")
        String status,

        @Pattern(regexp = "name|sku|category|unit|defaultSafetyStock|active|createdAt|updatedAt",
                message = "name, sku, category, unit, defaultSafetyStock, active, createdAt, updatedAt 중 하나여야 합니다.")
        String sort,

        @Pattern(regexp = "asc|desc", message = "asc, desc 중 하나여야 합니다.")
        String direction,

        @Min(value = 1, message = "1 이상이어야 합니다.")
        @Max(value = 100_000, message = "100000 이하여야 합니다.")
        Integer page,

        @Pattern(regexp = "10|20|50", message = "10, 20, 50 중 하나여야 합니다.")
        String size
) {
    /** API 정렬 이름 → 엔티티 필드 이름 (defaultSafetyStock만 다르다) */
    private static final Map<String, String> SORT_FIELDS = Map.of(
            "name", "name",
            "sku", "sku",
            "category", "category",
            "unit", "unit",
            "defaultSafetyStock", "safetyStock",
            "active", "active",
            "createdAt", "createdAt",
            "updatedAt", "updatedAt");

    /** 값이 없거나 비어 있으면 기본값. 이 생성자가 끝난 뒤에 검증이 돈다. */
    public ItemSearchRequest {
        keyword = blankToNull(keyword);
        category = blankToNull(category);
        status = defaultIfBlank(status, "ACTIVE");
        sort = defaultIfBlank(sort, "name");
        direction = defaultIfBlank(direction, "asc");
        page = (page == null) ? 1 : page;
        size = defaultIfBlank(size, "20");
    }

    /** 검증을 통과한 페이지 크기를 숫자로 돌려준다. */
    public int sizeValue() {
        return Integer.parseInt(size);
    }

    /**
     * Spring Data 페이지 요청으로 바꾼다. API page는 1부터, Pageable은 0부터.
     * 정렬 값이 같으면 SKU 오름차순으로 순서를 고정한다(sort=sku면 SKU가 이미 유일해서 덧붙이지 않음).
     */
    public Pageable toPageable() {
        Sort order = Sort.by(Sort.Direction.fromString(direction), SORT_FIELDS.get(sort));
        if (!"sku".equals(sort)) {
            order = order.and(Sort.by(Sort.Direction.ASC, "sku"));
        }
        return PageRequest.of(page - 1, sizeValue(), order);
    }

    private static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.strip();
    }

    private static String defaultIfBlank(String value, String defaultValue) {
        String stripped = blankToNull(value);
        return (stripped == null) ? defaultValue : stripped;
    }
}

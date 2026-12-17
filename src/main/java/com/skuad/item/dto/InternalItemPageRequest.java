package com.skuad.item.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

/** 사본 동기화용 부품 전체 목록 조건 (IT-API-09, 07 게시본). page는 1부터, size는 100~500(기본 500) */
public record InternalItemPageRequest(
        @Min(value = 1, message = "1 이상이어야 합니다.")
        @Max(value = 100_000, message = "100000 이하여야 합니다.")
        Integer page,

        @Min(value = 100, message = "100 이상이어야 합니다.")
        @Max(value = 500, message = "500 이하여야 합니다.")
        Integer size
) {
    public InternalItemPageRequest {
        page = (page == null) ? 1 : page;
        size = (size == null) ? 500 : size;
    }

    /** SKU 오름차순(SKU는 유일하므로 페이지 사이에 빠지거나 겹치는 부품이 없다). Pageable은 0부터 */
    public Pageable toPageable() {
        return PageRequest.of(page - 1, size, Sort.by(Sort.Direction.ASC, "sku"));
    }
}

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

    /**
     * SKU 오름차순, Pageable은 0부터. 도는 동안 부품이 새로 등록되지 않으면 페이지 사이에 빠지거나 겹치는 부품이 없다.
     * 도중에 등록되면 뒤 페이지가 밀려 같은 부품이 두 번 오거나 새 부품을 놓칠 수 있다: 두 번은 Inventory가 "더 최신일 때만" 반영해 결과가 같고,
     * 놓친 새 부품은 등록 커밋 뒤 IV-API-06으로 따로 가고, 그것도 실패하면 Inventory 재고 변경 때 IT-API-08로 보충된다(PR #20 리뷰)
     */
    public Pageable toPageable() {
        return PageRequest.of(page - 1, size, Sort.by(Sort.Direction.ASC, "sku"));
    }
}

package com.skuad.item.controller;

import com.skuad.item.dto.InternalItemPageRequest;
import com.skuad.item.dto.InternalItemResponse;
import com.skuad.item.dto.ItemLookupRequest;
import com.skuad.item.dto.ItemLookupResponse;
import com.skuad.item.global.response.ApiResponse;
import com.skuad.item.global.response.PageResponse;
import com.skuad.item.service.ItemLookupService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 서비스 간 내부 API. Gateway에 연결하지 않는다. 호출자 검사는 SecurityConfig */
@RestController
@RequestMapping("/internal/items")
@RequiredArgsConstructor
public class InternalItemController {

    private final ItemLookupService itemLookupService;

    /** IT-API-08 부품 일괄 조회 */
    @PostMapping("/lookup")
    public ApiResponse<ItemLookupResponse> lookup(@Valid @RequestBody ItemLookupRequest request) {
        return ApiResponse.ok(itemLookupService.lookup(request.skus()));
    }

    /** IT-API-09 사본 동기화용 부품 전체 목록(활성·비활성 모두, SKU 오름차순). Inventory 기동 맞춤이 부른다 */
    @GetMapping
    public ApiResponse<PageResponse<InternalItemResponse>> listAll(@Valid @ModelAttribute InternalItemPageRequest request) {
        return ApiResponse.ok(itemLookupService.listAll(request));
    }
}

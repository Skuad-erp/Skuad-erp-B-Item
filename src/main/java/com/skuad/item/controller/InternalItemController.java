package com.skuad.item.controller;

import com.skuad.item.dto.ItemLookupRequest;
import com.skuad.item.dto.ItemLookupResponse;
import com.skuad.item.global.response.ApiResponse;
import com.skuad.item.service.ItemLookupService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** 서비스 간 내부 API. Gateway에 연결하지 않는다. 서비스 JWT 검증은 인증 이슈(간트 3.4.5)에서 붙인다. */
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
}

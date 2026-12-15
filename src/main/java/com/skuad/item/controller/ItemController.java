package com.skuad.item.controller;

import java.net.URI;

import com.skuad.item.dto.ItemActivationRequest;
import com.skuad.item.dto.ItemCountResponse;
import com.skuad.item.dto.ItemCreateRequest;
import com.skuad.item.dto.ItemDetailResponse;
import com.skuad.item.dto.ItemListItemResponse;
import com.skuad.item.dto.ItemSearchRequest;
import com.skuad.item.dto.ItemUpdateRequest;
import com.skuad.item.global.response.ApiResponse;
import com.skuad.item.global.response.ListResponse;
import com.skuad.item.global.response.PageResponse;
import com.skuad.item.service.ItemService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.UriComponentsBuilder;

/** 화면용 부품 API */
@RestController
@RequestMapping("/api/items")
@RequiredArgsConstructor
public class ItemController {

    private final ItemService itemService;

    /** IT-API-01 부품 등록: 201 + Location + 등록된 부품 상세 */
    // create() uses ResponseEntity because registration must answer 201 Created with a Location header
    @PostMapping
    public ResponseEntity<ApiResponse<ItemDetailResponse>> create(@Valid @RequestBody ItemCreateRequest request) {
        ItemDetailResponse created = itemService.create(request);
        URI location = UriComponentsBuilder.fromPath("/api/items/{sku}")
                .buildAndExpand(created.sku())
                .toUri();
        return ResponseEntity.created(location).body(ApiResponse.ok(created));
    }

    /** IT-API-03 부품 상세 */
    @GetMapping("/{sku}")
    public ApiResponse<ItemDetailResponse> getDetail(@PathVariable String sku) {
        return ApiResponse.ok(itemService.getDetail(sku));
    }

    // 부품 목록 API
    // GET /api/items?keyword=…&status=…&sort=…&page=…&size=…
    // ModelAttribute = 쿼리 파라미터를 객체로 묶어 받는다
    /** IT-API-02 부품 목록: 검색·필터·정렬·페이지 */
    @GetMapping
    public ApiResponse<PageResponse<ItemListItemResponse>> search(@Valid @ModelAttribute ItemSearchRequest request) {
        return ApiResponse.ok(itemService.search(request));
    }

    /** IT-API-06 분류 목록. 고정 경로라 /{sku}보다 먼저 맞춰진다 */
    @GetMapping("/categories")
    public ApiResponse<ListResponse<String>> getCategories() {
        return ApiResponse.ok(itemService.getCategories());
    }

    /** IT-API-07 활성 부품 수(본사만, SecurityConfig) */
    @GetMapping("/active-count")
    public ApiResponse<ItemCountResponse> countActive() {
        return ApiResponse.ok(itemService.countActive());
    }

    /** IT-API-04 부품 수정: 보낸 칸만, version 필수 */
    @PatchMapping("/{sku}")
    public ApiResponse<ItemDetailResponse> update(@PathVariable String sku, @Valid @RequestBody ItemUpdateRequest request) {
        return ApiResponse.ok(itemService.update(sku, request));
    }

    /** IT-API-05 부품 활성 전환. 응답은 전환 뒤 상세(이미 그 상태여도 200) */
    @PatchMapping("/{sku}/activation")
    public ApiResponse<ItemDetailResponse> changeActivation(@PathVariable String sku,
                                                            @Valid @RequestBody ItemActivationRequest request) {
        return ApiResponse.ok(itemService.changeActivation(sku, request.active()));
    }
}

package com.skuad.item.controller;

import java.net.URI;

import com.skuad.item.dto.ItemCreateRequest;
import com.skuad.item.dto.ItemDetailResponse;
import com.skuad.item.dto.ItemListItemResponse;
import com.skuad.item.dto.ItemSearchRequest;
import com.skuad.item.global.response.ApiResponse;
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
}

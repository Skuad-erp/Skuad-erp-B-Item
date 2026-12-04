package com.skuad.item.controller;

import java.net.URI;

import com.skuad.item.dto.ItemCreateRequest;
import com.skuad.item.dto.ItemDetailResponse;
import com.skuad.item.global.response.ApiResponse;
import com.skuad.item.service.ItemService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

/** 화면용 부품 API */
@RestController
@RequestMapping("/api/items")
@RequiredArgsConstructor
public class ItemController {

    private final ItemService itemService;

    /** IT-API-01 부품 등록: 201 + Location + 등록된 부품 상세 */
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
}

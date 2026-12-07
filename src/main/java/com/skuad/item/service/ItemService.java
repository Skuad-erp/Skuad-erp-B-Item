package com.skuad.item.service;

import java.util.Locale;

import com.skuad.item.domain.Item;
import com.skuad.item.domain.ItemErrorCode;
import com.skuad.item.dto.ItemCreateRequest;
import com.skuad.item.dto.ItemDetailResponse;
import com.skuad.item.global.error.BusinessException;
import com.skuad.item.repository.ItemRepository;
import com.skuad.item.dto.ItemSearchRequest;
import com.skuad.item.repository.ItemSpecifications;
import com.skuad.item.dto.ItemListItemResponse;
import com.skuad.item.global.response.PageResponse;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.domain.Page;

/** 부품 등록·상세 (IT-API-01·03, FR-IT-01·02·04). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ItemService {

    /** V1__init.sql의 SKU 유일 제약 이름 */
    private static final String SKU_UNIQUE_CONSTRAINT = "uk_item_sku";

    private final ItemRepository itemRepository;

    /**
     * 부품 등록. SKU 중복은 두 겹으로 막는다.
     * 1) 먼저 조회해서 있으면 바로 거절 (대부분 여기서 걸림)
     * 2) 그 사이 다른 요청이 같은 SKU를 먼저 저장했으면 DB 유일 제약이 막고, 같은 오류로 바꾼다
     */
    @Transactional
    public ItemDetailResponse create(ItemCreateRequest request) {
        if (itemRepository.existsBySku(request.sku())) {
            throw new BusinessException(ItemErrorCode.ITEM_SKU_DUPLICATED);
        }
        try {
            Item saved = itemRepository.saveAndFlush(request.toEntity());
            return ItemDetailResponse.from(saved);
        } catch (DataIntegrityViolationException e) {
            if (isSkuDuplicate(e)) {
                throw new BusinessException(ItemErrorCode.ITEM_SKU_DUPLICATED);
            }
            throw e;
        }
    }

    /** 부품 상세. 경로의 SKU도 등록 때와 같이 정규화해서 찾는다. 비활성 부품도 조회된다. */
    public ItemDetailResponse getDetail(String rawSku) {
        String sku = (rawSku == null) ? "" : rawSku.strip().toUpperCase(Locale.ROOT);
        Item item = itemRepository.findBySku(sku)
                .orElseThrow(() -> new BusinessException(ItemErrorCode.ITEM_NOT_FOUND));
        return ItemDetailResponse.from(item);
    }

    /** DB 오류 중 SKU 유일 제약 위반만 골라낸다. 다른 제약 위반은 서버 잘못이라 그대로 500으로 보낸다. */
    private static boolean isSkuDuplicate(DataIntegrityViolationException e) {
        return e.getCause() instanceof ConstraintViolationException violation
                && SKU_UNIQUE_CONSTRAINT.equals(violation.getConstraintName());
    }

    /** IT-API-02 부품 목록: 조건 검색 + 정렬 + 페이지 */
    public PageResponse<ItemListItemResponse> search(ItemSearchRequest request) {
        Specification<Item> spec = Specification.allOf(
                ItemSpecifications.keywordContains(request.keyword()),
                ItemSpecifications.categoryEquals(request.category()),
                ItemSpecifications.statusIs(request.status()));
        Page<ItemListItemResponse> page = itemRepository.findAll(spec, request.toPageable())
                .map(ItemListItemResponse::from);
        return PageResponse.from(page);
    }
}

package com.skuad.item.service;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.skuad.item.domain.Item;
import com.skuad.item.domain.ItemErrorCode;
import com.skuad.item.dto.ItemCountResponse;
import com.skuad.item.dto.ItemCreateRequest;
import com.skuad.item.dto.ItemDetailResponse;
import com.skuad.item.dto.ItemListItemResponse;
import com.skuad.item.dto.ItemSearchRequest;
import com.skuad.item.dto.ItemUpdateRequest;
import com.skuad.item.global.error.BusinessException;
import com.skuad.item.global.error.CommonErrorCode;
import com.skuad.item.global.response.ListResponse;
import com.skuad.item.global.response.PageResponse;
import com.skuad.item.repository.ItemRepository;
import com.skuad.item.repository.ItemSpecifications;
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 부품 화면용 API (IT-API-01~07, FR-IT-01~08). 내부 조회는 ItemLookupService.
 * 등록·수정·활성 전환은 같은 트랜잭션에서 사본 보내기 보류 행을 남기고, 커밋 뒤 Inventory로 보낸다(ItemSnapshotSync, FR-IT-11)
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ItemService {

    /** V1__init.sql의 SKU 유일 제약 이름 */
    private static final String SKU_UNIQUE_CONSTRAINT = "uk_item_sku";

    /**
     * SKU로 쓸 수 없는 예약어(DEC-102). /api/items/{sku}와 같은 자리의 고정 경로라,
     * 이 SKU로 부품을 만들면 상세 조회가 분류 목록·활성 부품 수로 가 버린다
     */
    private static final Set<String> RESERVED_SKUS = Set.of("CATEGORIES", "ACTIVE-COUNT");

    private final ItemRepository itemRepository;
    private final ItemSnapshotSync itemSnapshotSync;

    /**
     * 부품 등록. SKU 중복은 두 겹으로 막는다.
     * 1) 먼저 조회해서 있으면 바로 거절 (대부분 여기서 걸림)
     * 2) 그 사이 다른 요청이 같은 SKU를 먼저 저장했으면 DB 유일 제약이 막고, 같은 오류로 바꾼다
     */
    @Transactional
    public ItemDetailResponse create(ItemCreateRequest request) {
        if (RESERVED_SKUS.contains(request.sku())) {
            throw new BusinessException(CommonErrorCode.VALIDATION_ERROR,
                    Map.of("sku", "시스템에서 쓰는 이름이라 SKU로 쓸 수 없습니다."));
        }
        if (itemRepository.existsBySku(request.sku())) {
            throw new BusinessException(ItemErrorCode.ITEM_SKU_DUPLICATED);
        }
        try {
            Item saved = itemRepository.saveAndFlush(request.toEntity());
            itemSnapshotSync.markChanged(saved.getSku());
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
        return ItemDetailResponse.from(find(rawSku));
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

    /**
     * IT-API-04 부품 수정. 보낸 칸만 바꾼다. SKU·단위는 지금 값과 다르면 400 IMMUTABLE_FIELD(D-06),
     * version이 다르면 409 + details.currentVersion(D-07). 확인과 저장 사이에 다른 수정이 끼어들면 @Version이 막고,
     * 이때는 최신 값을 모르므로 currentVersion 없이 409(Inventory 창고 수정과 같음). 비활성 부품도 수정 가능(DEC-107)
     */
    @Transactional
    public ItemDetailResponse update(String rawSku, ItemUpdateRequest request) {
        Item item = find(rawSku);

        Map<String, String> immutable = new LinkedHashMap<>();
        if (request.sku() != null && !request.sku().equals(item.getSku())) {
            immutable.put("sku", "SKU는 수정할 수 없습니다.");
        }
        if (request.unit() != null && !request.unit().equals(item.getUnit().name())) {
            immutable.put("unit", "단위는 수정할 수 없습니다.");
        }
        if (!immutable.isEmpty()) {
            throw new BusinessException(CommonErrorCode.IMMUTABLE_FIELD, immutable);
        }
        if (request.version() != item.getVersion()) {
            throw versionConflict(item);
        }

        if (request.name() != null) {
            item.rename(request.name());
        }
        if (request.category() != null) {
            item.changeCategory(request.category());
        }
        if (request.unitPrice() != null) {
            item.changeUnitPrice(request.unitPrice());
        }
        if (request.defaultSafetyStock() != null) {
            item.changeSafetyStock(request.defaultSafetyStock());
        }
        if (request.description() != null) {
            item.changeDescription(request.description().isBlank() ? null : request.description().strip());
        }
        return save(item);
    }

    /**
     * IT-API-05 부품 활성 전환(FR-IT-06). 이미 그 상태면 바꾸지 않고 200.
     * 재고가 남았거나 진행 중인 주문에 있어도 허용한다(D-08). 동시에 다른 수정이 끼어들면 409
     */
    @Transactional
    public ItemDetailResponse changeActivation(String rawSku, boolean active) {
        Item item = find(rawSku);
        if (item.isActive() == active) {
            return ItemDetailResponse.from(item);
        }
        item.changeActive(active);
        return save(item);
    }

    /** IT-API-06 분류 목록: 등록된 분류 값(비활성 부품 포함), 가나다순. 화면 드롭다운용(F-01) */
    public ListResponse<String> getCategories() {
        return ListResponse.of(itemRepository.findDistinctCategories());
    }

    /** IT-API-07 활성 부품 수(본사 대시보드 "총 SKU") */
    public ItemCountResponse countActive() {
        return new ItemCountResponse(itemRepository.countByActiveTrue());
    }

    private Item find(String rawSku) {
        String sku = (rawSku == null) ? "" : rawSku.strip().toUpperCase(Locale.ROOT);
        return itemRepository.findBySku(sku)
                .orElseThrow(() -> new BusinessException(ItemErrorCode.ITEM_NOT_FOUND));
    }

    /** 저장 직전 경합(@Version)은 최신 version을 모르므로 details 없이 409. 저장되면 사본 보내기 보류 행을 남긴다 */
    private ItemDetailResponse save(Item item) {
        Item saved;
        try {
            saved = itemRepository.saveAndFlush(item);
        } catch (ObjectOptimisticLockingFailureException e) {
            throw new BusinessException(ItemErrorCode.ITEM_VERSION_CONFLICT);
        }
        itemSnapshotSync.markChanged(saved.getSku());
        return ItemDetailResponse.from(saved);
    }

    private static BusinessException versionConflict(Item item) {
        return new BusinessException(ItemErrorCode.ITEM_VERSION_CONFLICT, Map.of("currentVersion", item.getVersion()));
    }

    /** DB 오류 중 SKU 유일 제약 위반만 골라낸다. 다른 제약 위반은 서버 잘못이라 그대로 500으로 보낸다. */
    private static boolean isSkuDuplicate(DataIntegrityViolationException e) {
        return e.getCause() instanceof ConstraintViolationException violation
                && SKU_UNIQUE_CONSTRAINT.equals(violation.getConstraintName());
    }
}

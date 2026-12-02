package com.skuad.item.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.skuad.item.domain.Item;
import com.skuad.item.dto.InternalItemResponse;
import com.skuad.item.dto.ItemLookupResponse;
import com.skuad.item.global.error.BusinessException;
import com.skuad.item.global.error.CommonErrorCode;
import com.skuad.item.repository.ItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 부품 일괄 조회 (IT-API-08, FR-IT-09).
 * SKU를 정규화(trim + 대문자)해 형식을 검사하고, 중복을 합친 뒤 한 번의 쿼리로 조회한다.
*/
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ItemLookupService {

    private static final Pattern SKU_PATTERN = Pattern.compile("^[A-Z0-9-]{1,50}$");

    private final ItemRepository itemRepository;

    public ItemLookupResponse lookup(List<String> rawSkus) {
        Set<String> skus = new TreeSet<>();
        List<String> invalidSkus = new ArrayList<>();

        for (String raw : rawSkus) {
            String sku = (raw == null) ? "" : raw.strip().toUpperCase(Locale.ROOT);
            if (SKU_PATTERN.matcher(sku).matches()) {
                skus.add(sku);
            } else {
                invalidSkus.add(String.valueOf(raw));
            }
        }

        if (!invalidSkus.isEmpty()) {
            throw new BusinessException(CommonErrorCode.VALIDATION_ERROR,
                    Map.of("skus", "형식이 올바르지 않은 SKU: " + String.join(", ", invalidSkus)));
        }

        List<Item> items = itemRepository.findAllBySkuInOrderBySkuAsc(skus);

        Set<String> foundSkus = items.stream()
                .map(Item::getSku)
                .collect(Collectors.toSet());
        List<String> missingSkus = skus.stream()
                .filter(sku -> !foundSkus.contains(sku))
                .toList();

        return new ItemLookupResponse(
                items.stream().map(InternalItemResponse::from).toList(),
                missingSkus);
    }
}

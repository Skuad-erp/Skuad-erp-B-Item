package com.skuad.item.dto;

import java.util.List;

public record ItemLookupResponse(List<InternalItemResponse> items, List<String> missingSkus) {
}

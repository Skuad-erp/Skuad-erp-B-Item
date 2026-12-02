package com.skuad.item.dto;

import java.util.List;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ItemLookupRequest(
        @NotNull(message = "필수 값입니다.")
        @Size(min = 1, max = 100, message = "1~100개까지 보낼 수 있습니다.")
        List<String> skus
) {
}

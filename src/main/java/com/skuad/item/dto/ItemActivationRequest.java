package com.skuad.item.dto;

import jakarta.validation.constraints.NotNull;

/** 부품 활성 전환 요청 (IT-API-05, FR-IT-06). active=false 비활성화, true 재활성화 */
public record ItemActivationRequest(
        @NotNull(message = "필수 값입니다.")
        Boolean active
) {
}

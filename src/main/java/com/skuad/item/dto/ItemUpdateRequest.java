package com.skuad.item.dto;

import java.util.Locale;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 부품 수정 요청 (IT-API-04, FR-IT-05). 보낸 칸만 바꾼다(null = 그대로).
 * - name·category: 보내면 빈 값 불가. description: 빈 문자열이면 지운다
 * - sku·unit은 바꿀 수 없다(D-06): 지금 값과 다르면 400 IMMUTABLE_FIELD (같은 값을 다시 보내는 건 허용)
 * - version: 화면에서 본 값. 지금 값과 다르면 409 ITEM_VERSION_CONFLICT(D-07)
 * - 비활성 부품도 수정할 수 있다(DEC-107): 신규 PO·SO에는 어차피 못 쓰고, 이미 있는 주문은 주문 때 저장한 값을 쓴다
 */
public record ItemUpdateRequest(
        String sku,

        String unit,

        @Pattern(regexp = NOT_BLANK, message = "빈 값으로 바꿀 수 없습니다.")
        @Size(max = 100, message = "100자 이하로 입력해 주세요.")
        String name,

        @Pattern(regexp = NOT_BLANK, message = "빈 값으로 바꿀 수 없습니다.")
        @Size(max = 50, message = "50자 이하로 입력해 주세요.")
        String category,

        @PositiveOrZero(message = "0 이상이어야 합니다.")
        Integer unitPrice,

        @PositiveOrZero(message = "0 이상이어야 합니다.")
        Integer defaultSafetyStock,

        @Size(max = 500, message = "500자 이하로 입력해 주세요.")
        String description,

        @NotNull(message = "필수 값입니다.")
        Long version
) {
    /**
     * 공백 아닌 글자가 하나라도 있어야 함(null은 @Pattern이 건너뛰어 "안 보냄"으로 남는다).
     * ".*\\S.*"는 줄바꿈이 섞인 긴 입력에서 되돌아가기가 늘어 처리 시간이 길이의 제곱으로 커져서(64,000자 약 7초),
     * 앞에서부터 첫 글자만 찾는 형태로 쓴다(PR #18 리뷰). 줄바꿈이 있어도 공백 아닌 글자가 있으면 통과(등록의 @NotBlank와 같음)
     */
    private static final String NOT_BLANK = "(?s)(?=.*?\\S).*";

    /** 등록 요청과 같은 정리: 앞뒤 공백 제거, SKU 대문자 */
    public ItemUpdateRequest {
        sku = (sku == null) ? null : sku.strip().toUpperCase(Locale.ROOT);
        unit = (unit == null) ? null : unit.strip();
        name = (name == null) ? null : name.strip();
        category = (category == null) ? null : category.strip();
    }
}

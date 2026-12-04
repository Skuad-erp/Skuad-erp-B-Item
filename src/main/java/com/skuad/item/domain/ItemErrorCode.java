package com.skuad.item.domain;

import com.skuad.item.global.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** 부품(Item) 업무 오류. 이름 규칙: ITEM_ 접두어 + 대문자 스네이크 (11/30 결정). */
public enum ItemErrorCode implements ErrorCode {

    ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "부품을 찾을 수 없습니다."),
    ITEM_SKU_DUPLICATED(HttpStatus.BAD_REQUEST, "이미 사용 중인 SKU입니다.");

    private final HttpStatus status;
    private final String message;

    ItemErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    @Override
    public HttpStatus status() {
        return status;
    }

    @Override
    public String code() {
        return name();
    }

    @Override
    public String message() {
        return message;
    }
}

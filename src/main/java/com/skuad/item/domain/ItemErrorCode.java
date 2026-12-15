package com.skuad.item.domain;

import com.skuad.item.global.error.ErrorCode;
import org.springframework.http.HttpStatus;

/** 부품(Item) 업무 오류. 이름 규칙: ITEM_ 접두어 + 대문자 스네이크 (11/30 결정). */
public enum ItemErrorCode implements ErrorCode {

    ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "부품을 찾을 수 없습니다."),
    ITEM_SKU_DUPLICATED(HttpStatus.BAD_REQUEST, "이미 사용 중인 SKU입니다."),
    /** 화면에서 본 version과 지금 version이 다름(FR-IT-05, AC-13). details.currentVersion(저장 직전 경합이면 없음) */
    ITEM_VERSION_CONFLICT(HttpStatus.CONFLICT, "다른 사용자가 먼저 수정했습니다. 최신 정보를 다시 불러와 주세요.");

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

package com.skuad.item.global.security;

/** 사용자 역할과 역할별 소속 유형 (User/Auth UserRole과 같은 값) */
public enum UserRole {
    ADMIN,
    HQ_MANAGER,
    HQ_STAFF,
    BRANCH_MANAGER,
    BRANCH_STAFF;

    /** 본사 3역할: 부품 등록·수정·활성 전환·활성 부품 수 */
    public static final String[] HQ = {"ADMIN", "HQ_MANAGER", "HQ_STAFF"};

    public String tenancyType() {
        return switch (this) {
            case ADMIN, HQ_MANAGER, HQ_STAFF -> "HQ";
            case BRANCH_MANAGER, BRANCH_STAFF -> "BRANCH";
        };
    }
}

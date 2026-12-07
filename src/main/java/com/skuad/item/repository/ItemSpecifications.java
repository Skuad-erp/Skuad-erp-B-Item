package com.skuad.item.repository;

import java.util.Locale;

import com.skuad.item.domain.Item;
import org.springframework.data.jpa.domain.Specification;

/**
 * 부품 목록 검색 조건 (IT-API-02, FR-IT-03).
 * 조건 하나 = 메서드 하나. 값이 없으면 "조건 없음"을 돌려줘서 필요한 조건만 조립된다.
 */
public final class ItemSpecifications {

    /** LIKE 패턴에서 %, _ 를 글자 그대로 찾게 할 이스케이프 문자 */
    private static final char LIKE_ESCAPE = '\\';

    private ItemSpecifications() {
    }

    /** 분류 정확히 일치 */
    public static Specification<Item> categoryEquals(String category) {
        if (category == null) {
            return Specification.unrestricted();
        }
        return (root, query, cb) -> cb.equal(root.get("category"), category);
    }

    /** 상태: ACTIVE → 활성만, INACTIVE → 비활성만, ALL → 조건 없음 */
    public static Specification<Item> statusIs(String status) {
        return switch (status) {
            case "ACTIVE" -> (root, query, cb) -> cb.isTrue(root.get("active"));
            case "INACTIVE" -> (root, query, cb) -> cb.isFalse(root.get("active"));
            default -> Specification.unrestricted();
        };
    }

    /** 검색어: 부품명 또는 SKU에 포함, 대소문자 무시, %·_ 는 글자 그대로 */
    public static Specification<Item> keywordContains(String keyword) {
        if (keyword == null) {
            return Specification.unrestricted();
        }
        String pattern = "%" + escapeLike(keyword.toLowerCase(Locale.ROOT)) + "%";
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get("name")), pattern, LIKE_ESCAPE),
                cb.like(cb.lower(root.get("sku")), pattern, LIKE_ESCAPE));
    }

    /** LIKE에서 특별한 의미가 있는 \ % _ 앞에 이스케이프 문자를 붙인다. \ 를 가장 먼저 바꿔야 한다 */
    private static String escapeLike(String value) {
        return value.replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_");
    }
}

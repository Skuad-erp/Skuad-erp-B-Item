package com.skuad.item.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.skuad.item.TestcontainersConfiguration;
import com.skuad.item.dto.ItemListItemResponse;
import com.skuad.item.dto.ItemSearchRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

/** 부품 목록 검색 조건 (시드 42종: 활성 40, 비활성 2) */
@SpringBootTest
@ActiveProfiles("dev")
@Import(TestcontainersConfiguration.class)
class ItemSearchTest {

    @Autowired
    ItemService itemService;

    @Test
    void 조건이_없으면_기본_상태_ACTIVE로_활성_부품만() {
        assertThat(search(null, null, null)).hasSize(40);
    }

    @Test
    void 상태_ALL은_전체_INACTIVE는_비활성만() {
        assertThat(search(null, null, "ALL")).hasSize(42);
        assertThat(search(null, null, "INACTIVE")).extracting(ItemListItemResponse::sku)
                .containsExactlyInAnyOrder("ENG-OIL-15W40-4L", "WPR-BLD-22");
    }

    @Test
    void 분류는_정확히_일치() {
        assertThat(search(null, "제동", "ALL")).hasSize(6)
                .allSatisfy(item -> assertThat(item.category()).isEqualTo("제동"));
    }

    @Test
    void 검색어는_부품명이나_SKU에_대소문자_무시_부분_일치() {
        assertThat(search("5w", null, "ALL")).hasSize(4);
        assertThat(search("eng-oil", null, "ALL")).extracting(ItemListItemResponse::sku)
                .allSatisfy(sku -> assertThat(sku).startsWith("ENG-OIL-"));
        assertThat(search("브레이크", null, "ALL")).hasSize(6);
    }

    @Test
    void 검색어의_퍼센트와_밑줄은_글자_그대로_찾는다() {
        assertThat(search("%", null, "ALL")).isEmpty();
        assertThat(search("_", null, "ALL")).isEmpty();
    }

    /** 한 페이지(50개)에 시드 42종이 다 들어오게 조회해서 목록만 꺼낸다 */
    private List<ItemListItemResponse> search(String keyword, String category, String status) {
        return itemService.search(new ItemSearchRequest(keyword, category, status, null, null, null, "50")).items();
    }
}

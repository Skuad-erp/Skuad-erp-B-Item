package com.skuad.item.controller;

import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import com.skuad.item.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

/**
 * IT-API-04 수정 · 05 활성 전환 · 06 분류 목록 · 07 활성 부품 수 · SKU 예약어(DEC-102).
 * 시드 42종(분류 8개, 비활성 2종: ENG-OIL-15W40-4L·WPR-BLD-22). 테스트마다 롤백. 권한은 SecurityConfigTest
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Import(TestcontainersConfiguration.class)
@Transactional
class ItemManageControllerTest {

    private static final String SKU = "BRK-PAD-FR-001";

    @Autowired
    MockMvc mockMvc;

    // ===== IT-API-04 수정 =====

    @Test
    void 보낸_칸만_바꾸고_version이_오른다() throws Exception {
        update(SKU, """
                {"name": " 브레이크 패드 (전륜) ", "unitPrice": 39000, "defaultSafetyStock": 30, "description": "  메모  ",
                 "sku": "brk-pad-fr-001", "unit": "SET", "version": 0}
                """)   // 같은 SKU·단위를 다시 보내는 건 허용
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sku").value(SKU))
                .andExpect(jsonPath("$.data.name").value("브레이크 패드 (전륜)"))
                .andExpect(jsonPath("$.data.category").value("제동"))   // 안 보낸 칸은 그대로
                .andExpect(jsonPath("$.data.unitPrice").value(39000))
                .andExpect(jsonPath("$.data.defaultSafetyStock").value(30))
                .andExpect(jsonPath("$.data.description").value("메모"))
                .andExpect(jsonPath("$.data.version").value(1));

        update(SKU, "{\"description\": \"\", \"version\": 1}")   // 빈 문자열은 설명 지우기
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.description").doesNotExist())
                .andExpect(jsonPath("$.data.version").value(2));
    }

    @Test
    void SKU나_단위를_바꾸려_하면_400_IMMUTABLE_FIELD() throws Exception {
        update(SKU, "{\"sku\": \"BRK-PAD-NEW\", \"unit\": \"EA\", \"version\": 0}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("IMMUTABLE_FIELD"))
                .andExpect(jsonPath("$.error.details.sku").exists())
                .andExpect(jsonPath("$.error.details.unit").exists());
    }

    @Test
    void 화면에서_본_version이_오래됐으면_409와_현재_version() throws Exception {
        update(SKU, "{\"name\": \"먼저 고침\", \"version\": 0}").andExpect(status().isOk());
        update(SKU, "{\"name\": \"늦게 고침\", \"version\": 0}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ITEM_VERSION_CONFLICT"))
                .andExpect(jsonPath("$.error.details.currentVersion").value(1));
        mockMvc.perform(get("/api/items/{sku}", SKU)).andExpect(jsonPath("$.data.name").value("먼저 고침"));
    }

    @Test
    void 잘못된_값은_400_VALIDATION_ERROR이고_없는_부품은_404() throws Exception {
        update(SKU, "{\"name\": \"  \", \"category\": \"\", \"unitPrice\": -1, \"defaultSafetyStock\": -1}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.details.name").exists())
                .andExpect(jsonPath("$.error.details.category").exists())
                .andExpect(jsonPath("$.error.details.unitPrice").exists())
                .andExpect(jsonPath("$.error.details.defaultSafetyStock").exists())
                .andExpect(jsonPath("$.error.details.version").exists());
        update("NO-SUCH-SKU", "{\"name\": \"없음\", \"version\": 0}")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("ITEM_NOT_FOUND"));
    }

    @Test
    void 줄바꿈이_섞인_아주_긴_이름도_바로_400() throws Exception {
        // 예전 정규식(".*\\S.*")은 이런 입력에서 길이의 제곱으로 느려졌다(64,000자 약 7초). 지금은 바로 끝난다
        String longName = "a".repeat(64_000) + "\\nB";
        assertTimeout(Duration.ofSeconds(2), () ->
                update(SKU, "{\"name\": \"" + longName + "\", \"version\": 0}")
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.error.details.name").exists()));   // 100자 초과
        update(SKU, "{\"name\": \" \\n\\t \", \"version\": 0}")   // 공백·줄바꿈만이면 빈 값
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details.name").exists());
    }

    @Test
    void 비활성_부품도_수정할_수_있다() throws Exception {
        // DEC-107: 비활성 부품은 신규 PO·SO에 못 쓰고, 이미 있는 주문은 주문 때 저장한 값을 쓰므로 수정을 막지 않는다
        update("WPR-BLD-22", "{\"unitPrice\": 12000, \"version\": 0}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.active").value(false))
                .andExpect(jsonPath("$.data.unitPrice").value(12000));
    }

    // ===== IT-API-05 활성 전환 =====

    @Test
    void 비활성화했다가_다시_활성화할_수_있다() throws Exception {
        activation("brk-pad-fr-001", false)   // SKU 정규화
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sku").value(SKU))
                .andExpect(jsonPath("$.data.active").value(false))
                .andExpect(jsonPath("$.data.version").value(1));
        mockMvc.perform(get("/api/items").param("status", "INACTIVE"))
                .andExpect(jsonPath("$.data.totalCount").value(3));
        activation(SKU, true)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.active").value(true))
                .andExpect(jsonPath("$.data.version").value(2));
    }

    @Test
    void 이미_그_상태면_바꾸지_않고_200() throws Exception {
        activation("WPR-BLD-22", false)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.active").value(false))
                .andExpect(jsonPath("$.data.version").value(0));
    }

    @Test
    void 활성_전환은_없는_부품이면_404이고_active가_없으면_400() throws Exception {
        activation("NO-SUCH-SKU", false)
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("ITEM_NOT_FOUND"));
        mockMvc.perform(patch("/api/items/{sku}/activation", SKU).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.details.active").exists());
    }

    // ===== IT-API-06 분류 목록 · 07 활성 부품 수 =====

    @Test
    void 분류_목록은_등록된_분류를_가나다순으로_준다() throws Exception {
        mockMvc.perform(get("/api/items/categories"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCount").value(8))
                .andExpect(jsonPath("$.data.items", contains(
                        "동력전달", "엔진/오일", "엔진/필터", "외장·기타", "전장", "점화", "제동", "현가·조향")));

        create("TEST-NEW-001", "타이어");   // 새 분류는 등록하면 바로 목록에 생긴다
        mockMvc.perform(get("/api/items/categories"))
                .andExpect(jsonPath("$.data.totalCount").value(9))
                .andExpect(jsonPath("$.data.items[7]").value("타이어"));   // ㅌ은 ㅎ(현가·조향) 앞
    }

    @Test
    void 활성_부품_수는_비활성을_뺀_수() throws Exception {
        mockMvc.perform(get("/api/items/active-count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.count").value(40));   // 42 - 비활성 2
        activation(SKU, false);
        mockMvc.perform(get("/api/items/active-count")).andExpect(jsonPath("$.data.count").value(39));
    }

    // ===== SKU 예약어 (DEC-102) =====

    @Test
    void 고정_경로와_같은_SKU는_등록할_수_없다() throws Exception {
        for (String sku : new String[]{"CATEGORIES", " active-count "}) {
            create(sku, "엔진/오일")
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                    .andExpect(jsonPath("$.error.details.sku").exists());
        }
    }

    // ===== 도우미 =====

    private ResultActions update(String sku, String body) throws Exception {
        return mockMvc.perform(patch("/api/items/{sku}", sku).contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions activation(String sku, boolean active) throws Exception {
        return mockMvc.perform(patch("/api/items/{sku}/activation", sku)
                .contentType(MediaType.APPLICATION_JSON).content("{\"active\": " + active + "}"));
    }

    private ResultActions create(String sku, String category) throws Exception {
        return mockMvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON).content("""
                {"sku": "%s", "name": "테스트 부품", "category": "%s", "unit": "EA", "unitPrice": 1000, "defaultSafetyStock": 1}
                """.formatted(sku, category)));
    }
}

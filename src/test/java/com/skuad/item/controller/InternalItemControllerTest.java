package com.skuad.item.controller;

import static org.hamcrest.Matchers.endsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Collections;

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

/** IT-API-08 부품 일괄 조회 · IT-API-09 사본 동기화용 전체 목록: 내부 API 계약(06·07 문서) 기준. 시드 42종(비활성 2종) */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Import(TestcontainersConfiguration.class)
class InternalItemControllerTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    void 정규화하고_중복을_합쳐_SKU_오름차순으로_돌려주고_없는_SKU를_알려_준다() throws Exception {
        lookup("{\"skus\": [\" eng-oil-5w30-1l \", \"NO-SUCH-SKU\", \"ENG-OIL-5W30-1L\", \"BRK-PAD-FR-001\"]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.items.length()").value(2))
                .andExpect(jsonPath("$.data.items[0].sku").value("BRK-PAD-FR-001"))
                .andExpect(jsonPath("$.data.items[1].sku").value("ENG-OIL-5W30-1L"))
                .andExpect(jsonPath("$.data.items[1].name").value("엔진오일 5W-30 1L"))
                .andExpect(jsonPath("$.data.items[1].category").value("엔진/오일"))
                .andExpect(jsonPath("$.data.items[1].unit").value("EA"))
                .andExpect(jsonPath("$.data.items[1].unitPrice").value(8500))
                .andExpect(jsonPath("$.data.items[1].defaultSafetyStock").value(50))
                .andExpect(jsonPath("$.data.items[1].active").value(true))
                .andExpect(jsonPath("$.data.items[1].updatedAt").value(endsWith("+09:00")))
                .andExpect(jsonPath("$.data.missingSkus.length()").value(1))
                .andExpect(jsonPath("$.data.missingSkus[0]").value("NO-SUCH-SKU"));
    }

    @Test
    void 비활성_부품도_active_false로_돌려준다() throws Exception {
        lookup("{\"skus\": [\"WPR-BLD-22\"]}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].sku").value("WPR-BLD-22"))
                .andExpect(jsonPath("$.data.items[0].active").value(false))
                .andExpect(jsonPath("$.data.missingSkus.length()").value(0));
    }

    @Test
    void 형식이_틀린_SKU는_모두_모아_400으로_알려_준다() throws Exception {
        lookup("{\"skus\": [\"abc!\", null, \"ENG-OIL-5W30-1L\"]}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.details.skus").value("형식이 올바르지 않은 SKU: abc!, null"));
    }

    @Test
    void 개수는_중복을_합치기_전_보낸_배열로_센다() throws Exception {
        lookup(skusOf(100))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1));
        lookup(skusOf(101))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details.skus").value("1~100개까지 보낼 수 있습니다."));
    }

    @Test
    void 빈_배열이나_skus가_없으면_400() throws Exception {
        lookup("{\"skus\": []}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details.skus").value("1~100개까지 보낼 수 있습니다."));
        lookup("{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details.skus").value("필수 값입니다."));
    }

    // ===== IT-API-09 =====

    @Test
    void 전체_목록은_기본_500건씩_SKU_오름차순으로_비활성_부품까지_돌려준다() throws Exception {
        mockMvc.perform(get("/internal/items"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.totalCount").value(42))
                .andExpect(jsonPath("$.data.totalPages").value(1))
                .andExpect(jsonPath("$.data.items.length()").value(42))
                .andExpect(jsonPath("$.data.items[0].sku").value("AIR-FLT-002"))
                .andExpect(jsonPath("$.data.items[?(@.sku == 'WPR-BLD-22')].active").value(false))
                .andExpect(jsonPath("$.data.items[0].unitPrice").exists())
                .andExpect(jsonPath("$.data.items[0].updatedAt").value(endsWith("+09:00")));
    }

    @Test
    void 범위_밖_페이지는_items만_비고_건수는_그대로() throws Exception {
        mockMvc.perform(get("/internal/items").param("page", "2").param("size", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0))
                .andExpect(jsonPath("$.data.totalCount").value(42))
                .andExpect(jsonPath("$.data.totalPages").value(1));
    }

    @Test
    void page는_1부터_size는_100에서_500까지() throws Exception {
        mockMvc.perform(get("/internal/items").param("page", "0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.details.page").exists());
        mockMvc.perform(get("/internal/items").param("size", "99"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details.size").exists());
        mockMvc.perform(get("/internal/items").param("size", "501"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details.size").exists());
        mockMvc.perform(get("/internal/items").param("page", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("REQUEST_INVALID_FORMAT"));
    }

    private ResultActions lookup(String body) throws Exception {
        return mockMvc.perform(post("/internal/items/lookup")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    /** 같은 SKU를 count번 담은 요청 본문 */
    private static String skusOf(int count) {
        return "{\"skus\": [" + String.join(",", Collections.nCopies(count, "\"ENG-OIL-5W30-1L\"")) + "]}";
    }
}

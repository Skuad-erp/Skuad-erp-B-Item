package com.skuad.item.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.skuad.item.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** IT-API-02 부품 목록 (시드 42종: 활성 40, 비활성 2) */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Import(TestcontainersConfiguration.class)
class ItemListControllerTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    void 기본값은_활성_부품을_부품명_가나다순으로_20개씩() throws Exception {
        mockMvc.perform(get("/api/items"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.items.length()").value(20))
                .andExpect(jsonPath("$.data.totalCount").value(40))
                .andExpect(jsonPath("$.data.totalPages").value(2))
                .andExpect(jsonPath("$.data.items[0].name").value("CV조인트 (전륜)"))
                .andExpect(jsonPath("$.data.items[1].name").value("기어오일 75W-90 1L"))
                .andExpect(jsonPath("$.data.items[2].name").value("드라이브샤프트 (후륜)"))
                .andExpect(jsonPath("$.data.items[0].defaultSafetyStock").exists())
                .andExpect(jsonPath("$.data.items[0].description").doesNotExist())
                .andExpect(jsonPath("$.data.items[0].version").doesNotExist());
    }

    @Test
    void 정렬_값이_같으면_SKU_오름차순() throws Exception {
        mockMvc.perform(get("/api/items").param("sort", "category").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].sku").value("CLT-CVR-MED-01"))
                .andExpect(jsonPath("$.data.items[1].sku").value("CLT-DSK-MED-01"))
                .andExpect(jsonPath("$.data.items[2].sku").value("CV-JNT-FR-01"))
                .andExpect(jsonPath("$.data.items[3].sku").value("DRV-SHF-RR-01"))
                .andExpect(jsonPath("$.data.items[4].sku").value("TIM-BLT-V6-02"))
                .andExpect(jsonPath("$.data.items[5].category").value("엔진/오일"));
    }

    @Test
    void 기본_안전재고_내림차순_정렬() throws Exception {
        mockMvc.perform(get("/api/items").param("sort", "defaultSafetyStock").param("direction", "desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].sku").value("OIL-FLT-001"))
                .andExpect(jsonPath("$.data.items[0].defaultSafetyStock").value(80))
                .andExpect(jsonPath("$.data.items[1].sku").value("AIR-FLT-002"))
                .andExpect(jsonPath("$.data.items[2].sku").value("ENG-OIL-5W30-1L"))
                .andExpect(jsonPath("$.data.items[3].sku").value("WSH-FLU-2L"));
    }

    @Test
    void 범위_밖_페이지는_items만_비고_건수와_페이지_수는_유지() throws Exception {
        mockMvc.perform(get("/api/items").param("page", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0))
                .andExpect(jsonPath("$.data.totalCount").value(40))
                .andExpect(jsonPath("$.data.totalPages").value(2));
    }

    @Test
    void 조건에_맞는_부품이_없으면_빈_목록과_0() throws Exception {
        mockMvc.perform(get("/api/items").param("keyword", "없는부품"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0))
                .andExpect(jsonPath("$.data.totalCount").value(0))
                .andExpect(jsonPath("$.data.totalPages").value(0));
    }

    @Test
    void 검색어와_상태를_함께_적용() throws Exception {
        mockMvc.perform(get("/api/items").param("keyword", "brk-pad"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalCount").value(2))
                .andExpect(jsonPath("$.data.items[0].sku").value("BRK-PAD-FR-001"))
                .andExpect(jsonPath("$.data.items[1].sku").value("BRK-PAD-RR-001"));
        mockMvc.perform(get("/api/items").param("keyword", "wpr-bld").param("status", "INACTIVE"))
                .andExpect(jsonPath("$.data.totalCount").value(1))
                .andExpect(jsonPath("$.data.items[0].sku").value("WPR-BLD-22"));
    }

    @Test
    void 허용되지_않은_값은_400_VALIDATION_ERROR와_필드별_메시지() throws Exception {
        mockMvc.perform(get("/api/items").param("page", "0").param("size", "15")
                        .param("sort", "price").param("direction", "up").param("status", "ON"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.details.page").value("1 이상이어야 합니다."))
                .andExpect(jsonPath("$.error.details.size").value("10, 20, 50 중 하나여야 합니다."))
                .andExpect(jsonPath("$.error.details.sort").exists())
                .andExpect(jsonPath("$.error.details.direction").value("asc, desc 중 하나여야 합니다."))
                .andExpect(jsonPath("$.error.details.status").value("ACTIVE, INACTIVE, ALL 중 하나여야 합니다."));
        mockMvc.perform(get("/api/items").param("page", "100001"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details.page").value("100000 이하여야 합니다."));
    }

    @Test
    void 숫자_칸에_숫자가_아니면_400_REQUEST_INVALID_FORMAT() throws Exception {
        mockMvc.perform(get("/api/items").param("page", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("REQUEST_INVALID_FORMAT"))
                .andExpect(jsonPath("$.error.details").doesNotExist());
    }
}

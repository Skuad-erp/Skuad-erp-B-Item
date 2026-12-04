package com.skuad.item.controller;

import static org.hamcrest.Matchers.endsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
 * IT-API-01 부품 등록 · IT-API-03 부품 상세.
 * 테스트마다 트랜잭션을 롤백해서, 등록한 부품이 다른 테스트(시드 42종 개수 확인 등)에 남지 않게 한다.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Import(TestcontainersConfiguration.class)
@Transactional
class ItemControllerTest {

    @Autowired
    MockMvc mockMvc;

    @Test
    void 등록하면_201과_Location_헤더와_정리된_부품_상세를_돌려준다() throws Exception {
        create("""
                {"sku": " test-new-001 ", "name": " 테스트 부품 ", "category": "브레이크", "unit": "SET",
                 "unitPrice": 12000, "defaultSafetyStock": 3, "description": "   "}
                """)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/items/TEST-NEW-001"))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.sku").value("TEST-NEW-001"))
                .andExpect(jsonPath("$.data.name").value("테스트 부품"))
                .andExpect(jsonPath("$.data.unit").value("SET"))
                .andExpect(jsonPath("$.data.unitPrice").value(12000))
                .andExpect(jsonPath("$.data.defaultSafetyStock").value(3))
                .andExpect(jsonPath("$.data.description").doesNotExist())
                .andExpect(jsonPath("$.data.active").value(true))
                .andExpect(jsonPath("$.data.version").value(0))
                .andExpect(jsonPath("$.data.createdAt").value(endsWith("+09:00")))
                .andExpect(jsonPath("$.data.updatedAt").value(endsWith("+09:00")));

        // 등록한 부품을 소문자 SKU로 상세 조회해도 찾는다
        mockMvc.perform(get("/api/items/test-new-001"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sku").value("TEST-NEW-001"))
                .andExpect(jsonPath("$.data.name").value("테스트 부품"));
    }

    @Test
    void 이미_있는_SKU면_대소문자가_달라도_400_ITEM_SKU_DUPLICATED() throws Exception {
        create("""
                {"sku": "eng-oil-5w30-1l", "name": "중복 부품", "category": "엔진/오일", "unit": "EA",
                 "unitPrice": 1000, "defaultSafetyStock": 0}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("ITEM_SKU_DUPLICATED"))
                .andExpect(jsonPath("$.error.message").value("이미 사용 중인 SKU입니다."))
                .andExpect(jsonPath("$.error.details").doesNotExist());
    }

    @Test
    void 입력값이_틀리면_400_VALIDATION_ERROR와_필드별_메시지() throws Exception {
        create("{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.details.sku").value("필수 값입니다."))
                .andExpect(jsonPath("$.error.details.name").value("필수 값입니다."))
                .andExpect(jsonPath("$.error.details.category").value("필수 값입니다."))
                .andExpect(jsonPath("$.error.details.unit").value("필수 값입니다."))
                .andExpect(jsonPath("$.error.details.unitPrice").value("필수 값입니다."))
                .andExpect(jsonPath("$.error.details.defaultSafetyStock").value("필수 값입니다."));

        create("""
                {"sku": "A_1!", "name": "부품", "category": "기타", "unit": "KG",
                 "unitPrice": -1, "defaultSafetyStock": 0}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.details.sku").value("영문 대문자·숫자·하이픈 1~50자로 입력해 주세요."))
                .andExpect(jsonPath("$.error.details.unit").value("EA, SET, L, BOX 중 하나여야 합니다."))
                .andExpect(jsonPath("$.error.details.unitPrice").value("0 이상이어야 합니다."));
    }

    @Test
    void 정수_칸에_소수가_오면_400_REQUEST_INVALID_FORMAT() throws Exception {
        create("""
                {"sku": "TEST-FLOAT-1", "name": "부품", "category": "기타", "unit": "EA",
                 "unitPrice": 1.5, "defaultSafetyStock": 0}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("REQUEST_INVALID_FORMAT"));
    }

    @Test
    void 상세는_비활성_부품도_돌려주고_없는_SKU는_404_ITEM_NOT_FOUND() throws Exception {
        mockMvc.perform(get("/api/items/WPR-BLD-22"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sku").value("WPR-BLD-22"))
                .andExpect(jsonPath("$.data.active").value(false));

        mockMvc.perform(get("/api/items/NO-SUCH-SKU"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("ITEM_NOT_FOUND"))
                .andExpect(jsonPath("$.error.message").value("부품을 찾을 수 없습니다."));
    }

    private ResultActions create(String body) throws Exception {
        return mockMvc.perform(post("/api/items")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }
}

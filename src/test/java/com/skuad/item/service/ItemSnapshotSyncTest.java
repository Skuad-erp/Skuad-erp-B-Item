package com.skuad.item.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.function.BooleanSupplier;

import com.skuad.item.TestcontainersConfiguration;
import com.skuad.item.client.InventoryClient;
import com.skuad.item.client.InventoryClient.InventoryUnavailableException;
import com.skuad.item.repository.ItemSyncPendingRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * 부품 사본 보내기 (FR-IT-11, DEC-113 ③④). Inventory 호출은 InventoryClient를 가짜로 바꿔서 본다.
 * 커밋 뒤에 보내야 하므로 이 클래스는 @Transactional을 붙이지 않는다 → 테스트마다 새 SKU를 만들고, 보류 행은 매번 비운다.
 * 보내기를 켠 설정(sync-enabled=true)이라 다른 테스트와 컨텍스트·DB가 따로다. 자동 재시도는 1시간으로 늦춰 테스트에 끼어들지 않게 하고 직접 부른다
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("dev")
@Import(TestcontainersConfiguration.class)
@TestPropertySource(properties = {"item.inventory.sync-enabled=true", "item.inventory.retry-interval-ms=3600000"})
class ItemSnapshotSyncTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    ItemSnapshotSync itemSnapshotSync;

    @Autowired
    ItemSyncPendingRepository pendingRepository;

    @MockitoBean
    InventoryClient inventoryClient;

    @BeforeEach
    void clearPending() {
        jdbcTemplate.update("DELETE FROM item_sync_pending");
    }

    @Test
    void 등록하면_커밋_뒤_지금_값을_보내고_성공하면_보류_행을_지운다() throws Exception {
        create("SYNC-T-001").andExpect(status().isCreated());

        verify(inventoryClient, timeout(5000)).putSnapshot(argThat(item -> "SYNC-T-001".equals(item.getSku())
                && "동기화 부품".equals(item.getName()) && item.isActive()));
        awaitTrue(() -> pendingCount("SYNC-T-001") == 0);
    }

    @Test
    void 수정과_활성_전환도_바뀐_값을_보낸다() throws Exception {
        create("SYNC-T-002").andExpect(status().isCreated());
        awaitTrue(() -> pendingCount("SYNC-T-002") == 0);

        mockMvc.perform(patch("/api/items/SYNC-T-002").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"이름 바꿈\", \"version\": 0}"))
                .andExpect(status().isOk());
        verify(inventoryClient, timeout(5000)).putSnapshot(argThat(item -> "이름 바꿈".equals(item.getName())));

        activation("SYNC-T-002", false).andExpect(status().isOk());
        verify(inventoryClient, timeout(5000)).putSnapshot(argThat(item -> "SYNC-T-002".equals(item.getSku()) && !item.isActive()));
        awaitTrue(() -> pendingCount("SYNC-T-002") == 0);
    }

    @Test
    void 보내기에_실패하면_보류_행이_남고_1분_뒤로_다시_잡힌다() throws Exception {
        willThrow(new InventoryUnavailableException("down", null)).given(inventoryClient).putSnapshot(any());

        create("SYNC-T-003").andExpect(status().isCreated());   // Inventory가 죽어도 부품 등록은 성공

        awaitTrue(() -> attemptCount("SYNC-T-003") == 1);
        Map<String, Object> row = pending("SYNC-T-003");
        assertThat(row.get("last_error")).isEqualTo("down");
        assertThat((Double) row.get("wait_seconds")).isBetween(50.0, 70.0);
    }

    @Test
    void 실패가_이어지면_간격이_2배씩_늘고_10분에서_멈춘다() {
        willThrow(new InventoryUnavailableException("down", null)).given(inventoryClient).putSnapshot(any());
        String sku = "ENG-OIL-5W30-1L";
        jdbcTemplate.update("INSERT INTO item_sync_pending (sku, attempt_count, next_attempt_at) VALUES (?, 2, now())", sku);

        itemSnapshotSync.send(sku);
        assertThat(attemptCount(sku)).isEqualTo(3);
        assertThat((Double) pending(sku).get("wait_seconds")).isBetween(230.0, 250.0);   // 2^2 = 4분

        jdbcTemplate.update("UPDATE item_sync_pending SET attempt_count = 5 WHERE sku = ?", sku);
        itemSnapshotSync.send(sku);
        assertThat((Double) pending(sku).get("wait_seconds")).isBetween(590.0, 610.0);   // 2^5 = 32분 → 10분

        // 장애가 아주 오래 이어져도(1024회 이상) 간격 계산이 넘치지 않고 10분을 유지한다
        jdbcTemplate.update("UPDATE item_sync_pending SET attempt_count = 2000 WHERE sku = ?", sku);
        itemSnapshotSync.send(sku);
        assertThat(attemptCount(sku)).isEqualTo(2001);
        assertThat((Double) pending(sku).get("wait_seconds")).isBetween(590.0, 610.0);
    }

    @Test
    void 재시도는_시각이_지난_보류_행만_보낸다() {
        jdbcTemplate.update("INSERT INTO item_sync_pending (sku, attempt_count, next_attempt_at) VALUES (?, 1, now() - interval '1 second')",
                "ENG-OIL-5W30-1L");
        jdbcTemplate.update("INSERT INTO item_sync_pending (sku, attempt_count, next_attempt_at) VALUES (?, 1, now() + interval '5 minutes')",
                "BRK-PAD-FR-001");

        itemSnapshotSync.retryDue();

        verify(inventoryClient).putSnapshot(argThat(item -> "ENG-OIL-5W30-1L".equals(item.getSku())));
        verify(inventoryClient, never()).putSnapshot(argThat(item -> "BRK-PAD-FR-001".equals(item.getSku())));
        assertThat(pendingCount("ENG-OIL-5W30-1L")).isZero();
        assertThat(pendingCount("BRK-PAD-FR-001")).isEqualTo(1);
    }

    @Test
    void 보내는_사이에_부품이_또_바뀌면_보류_행을_지우지_않는다() {
        String sku = "BRK-PAD-FR-001";
        pendingRepository.markPending(sku);
        // Inventory 응답을 기다리는 동안 다른 요청이 같은 부품을 바꿔 바뀜을 다시 기록한 상황
        willAnswer(invocation -> {
            pendingRepository.markPending(sku);
            return null;
        }).given(inventoryClient).putSnapshot(any());

        itemSnapshotSync.send(sku);

        assertThat(pendingCount(sku)).isEqualTo(1);   // 새 값을 다음에 다시 보낸다
    }

    @Test
    void 보내는_사이에_또_바뀐_뒤_옛_보내기가_실패하면_새_바뀜의_재시도_정보는_그대로() {
        String sku = "BRK-PAD-FR-001";
        pendingRepository.markPending(sku);
        // 옛 값을 보내는 동안 새 바뀜이 기록되고, 옛 보내기는 실패
        willAnswer(invocation -> {
            pendingRepository.markPending(sku);
            throw new InventoryUnavailableException("old send failed", null);
        }).given(inventoryClient).putSnapshot(any());

        itemSnapshotSync.send(sku);

        Map<String, Object> row = pending(sku);
        assertThat(row.get("attempt_count")).isEqualTo(0);   // 새 바뀜은 아직 한 번도 보내 보지 않음
        assertThat(row.get("last_error")).isNull();
        assertThat((Double) row.get("wait_seconds")).isBetween(50.0, 70.0);   // 새 바뀜의 첫 재시도(1분 뒤) 그대로
    }

    @Test
    void 저장이_실패하거나_바뀐_게_없으면_보류_행도_보내기도_없다() throws Exception {
        create("SYNC-T-004").andExpect(status().isCreated());
        awaitTrue(() -> pendingCount("SYNC-T-004") == 0);
        reset(inventoryClient);

        // version이 달라 409 → 트랜잭션 롤백
        mockMvc.perform(patch("/api/items/SYNC-T-004").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"충돌\", \"version\": 9}"))
                .andExpect(status().isConflict());
        // 이미 활성인데 활성으로: 바꾸지 않음
        activation("SYNC-T-004", true).andExpect(status().isOk());

        Thread.sleep(300);
        assertThat(pendingCount("SYNC-T-004")).isZero();
        verify(inventoryClient, never()).putSnapshot(any());
    }

    // ===== 도우미 =====

    private ResultActions create(String sku) throws Exception {
        return mockMvc.perform(post("/api/items").contentType(MediaType.APPLICATION_JSON).content("""
                {"sku": "%s", "name": "동기화 부품", "category": "엔진/오일", "unit": "EA",
                 "unitPrice": 1000, "defaultSafetyStock": 5}""".formatted(sku)));
    }

    private ResultActions activation(String sku, boolean active) throws Exception {
        return mockMvc.perform(patch("/api/items/{sku}/activation", sku).contentType(MediaType.APPLICATION_JSON)
                .content("{\"active\": " + active + "}"));
    }

    private int pendingCount(String sku) {
        Integer count = jdbcTemplate.queryForObject("SELECT count(*) FROM item_sync_pending WHERE sku = ?", Integer.class, sku);
        return count == null ? 0 : count;
    }

    private int attemptCount(String sku) {
        return jdbcTemplate.query("SELECT attempt_count FROM item_sync_pending WHERE sku = ?",
                (rs, row) -> rs.getInt(1), sku).stream().findFirst().orElse(-1);
    }

    private Map<String, Object> pending(String sku) {
        return jdbcTemplate.queryForMap("""
                SELECT attempt_count, last_error, EXTRACT(EPOCH FROM (next_attempt_at - now()))::float8 AS wait_seconds
                FROM item_sync_pending WHERE sku = ?""", sku);
    }

    /** 커밋 뒤 별도 스레드에서 끝나는 일을 최대 5초 기다린다 */
    private static void awaitTrue(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("5초 안에 조건이 맞지 않았습니다.");
            }
            Thread.sleep(50);
        }
    }
}

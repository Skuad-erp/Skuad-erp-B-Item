package com.skuad.item.service;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.skuad.item.client.InventoryClient;
import com.skuad.item.domain.Item;
import com.skuad.item.repository.ItemRepository;
import com.skuad.item.repository.ItemSyncPendingRepository;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 부품 사본 보내기 (FR-IT-11, DEC-113 ③④). 부품 등록·수정·활성 전환 때:
 * 1) 같은 트랜잭션에서 보류 행을 남긴다(markChanged) → 부품 저장이 롤백되면 보류 행도 없다
 * 2) 커밋 뒤 별도 스레드에서 Inventory IV-API-06으로 지금 값을 보낸다 → 부품 저장 응답을 늦추지 않는다
 * 3) 실패하면 보류 행에 남아 1분마다 재시도(1·2·4…분 간격, 최대 10분, 성공할 때까지)
 * 보내는 값은 항상 "보내는 시점의 부품"이라, 늦게 도착해도 Inventory가 더 최신 시각만 반영한다.
 * item.inventory.sync-enabled=false(dev 기본)면 보류 행만 남기고 보내지 않는다
 */
@Slf4j
@Component
public class ItemSnapshotSync {

    /** 재시도 한 번에 보내는 최대 수 */
    static final int RETRY_BATCH = 100;

    private final ItemSyncPendingRepository pendingRepository;
    private final ItemRepository itemRepository;
    private final InventoryClient inventoryClient;
    private final boolean enabled;
    /** 커밋 뒤 보내기 전용 스레드 2개. 대기열이 차면 보류 행에 맡긴다(재시도가 줍는다) */
    private final ExecutorService executor;

    public ItemSnapshotSync(ItemSyncPendingRepository pendingRepository, ItemRepository itemRepository,
                            InventoryClient inventoryClient,
                            @Value("${item.inventory.sync-enabled:true}") boolean enabled) {
        this.pendingRepository = pendingRepository;
        this.itemRepository = itemRepository;
        this.inventoryClient = inventoryClient;
        this.enabled = enabled;
        AtomicInteger threadNo = new AtomicInteger();
        this.executor = new ThreadPoolExecutor(2, 2, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(1000), runnable -> {
            Thread thread = new Thread(runnable, "item-snapshot-sync-" + threadNo.incrementAndGet());
            thread.setDaemon(true);
            return thread;
        });
    }

    /** 부품을 바꾼 트랜잭션 안에서 부른다 */
    public void markChanged(String sku) {
        pendingRepository.markPending(sku);
        if (!enabled) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    sendLater(sku);
                }
            });
        } else {
            sendLater(sku);
        }
    }

    /** 다음 시도 시각이 지난 보류 행을 다시 보낸다(1분마다, 직전 실행이 끝난 뒤부터 잰다) */
    @Scheduled(fixedDelayString = "${item.inventory.retry-interval-ms:60000}",
            initialDelayString = "${item.inventory.retry-interval-ms:60000}")
    public void retryDue() {
        if (!enabled) {
            return;
        }
        pendingRepository.findDue(RETRY_BATCH).forEach(this::send);
    }

    /**
     * 한 SKU의 지금 값을 보낸다. 보내기 전에 바뀜 기록 시각을 읽어 두고, 성공하면 그 시각 그대로일 때만 보류 행을 지운다
     * (보내는 사이에 다시 바뀌었으면 남겨서 새 값을 다시 보낸다).
     * 예외를 밖으로 던지지 않는다: 한 SKU의 실패(실패 기록 자체의 오류 포함)가 재시도 묶음의 나머지 SKU를 멈추지 않게(PR #20 리뷰)
     */
    public void send(String sku) {
        Optional<OffsetDateTime> markedAt = Optional.empty();
        try {
            markedAt = pendingRepository.findMarkedAt(sku);
            Item item = itemRepository.findBySku(sku)
                    .orElseThrow(() -> new IllegalStateException("부품이 없습니다: " + sku));
            inventoryClient.putSnapshot(item);
            markedAt.ifPresent(at -> pendingRepository.deleteIfUnchanged(sku, at));
        } catch (RuntimeException e) {
            log.warn("부품 사본 보내기 실패(보류 행에 남겨 재시도) sku={}: {}", sku, e.getMessage());
            markedAt.ifPresent(at -> recordFailure(sku, at, e));
        }
    }

    /** 보류 행이 없었으면(이미 다른 보내기가 끝냄) 실패를 남길 곳이 없다. 그사이 새로 바뀌었으면 그 바뀜이 자기 보내기·재시도로 처리된다 */
    private void recordFailure(String sku, OffsetDateTime markedAt, RuntimeException cause) {
        try {
            pendingRepository.recordFailure(sku, markedAt, cause.getMessage());
        } catch (RuntimeException e) {
            log.error("부품 사본 보내기 실패 기록도 실패(다음 재시도 때 다시 시도) sku={}", sku, e);
        }
    }

    private void sendLater(String sku) {
        try {
            executor.execute(() -> send(sku));
        } catch (RejectedExecutionException e) {
            log.warn("부품 사본 보내기 대기열이 가득 참(보류 행에 남겨 재시도) sku={}", sku);
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdown();
    }
}

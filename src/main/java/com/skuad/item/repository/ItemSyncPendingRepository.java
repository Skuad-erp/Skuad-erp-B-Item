package com.skuad.item.repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * 사본 보내기 보류 행(item_sync_pending, FR-IT-11·DEC-113). "Inventory에 아직 보내지 못했을 수 있는 SKU" 목록.
 * - updated_at = 마지막으로 "바뀜"을 기록한 시각. 보내기에 성공해도 그사이 다시 바뀌었으면(updated_at이 달라졌으면) 지우지 않는다
 * - 실패 기록(recordFailure)은 updated_at을 건드리지 않고, 보내기 전에 읽은 기록 시각과 같을 때만 남긴다(바뀜 기록과 구분)
 */
@Repository
@RequiredArgsConstructor
public class ItemSyncPendingRepository {

    /** 보내기 재시도 간격 상한(분). 1·2·4·8·10·10…분 */
    static final int MAX_BACKOFF_MINUTES = 10;
    /** 거듭제곱 지수 상한: 2^4 = 16분이면 이미 상한(10분)을 넘으므로 그 이상은 계산하지 않는다(실패가 오래 이어져도 넘침 없음) */
    static final int MAX_BACKOFF_EXPONENT = 4;

    private final NamedParameterJdbcTemplate jdbcTemplate;

    /**
     * 부품이 바뀐 트랜잭션 안에서 부른다. 이미 있으면 시도 횟수·지난 오류를 지운다(새 바뀜은 아직 보내 보지 않음).
     * 다음 시도는 1분 뒤: 바로 보내기(커밋 뒤)가 먼저 하고, 그게 실패하거나 서버가 내려가 못 했을 때만 재시도가 줍는다.
     * updated_at은 clock_timestamp(): 같은 트랜잭션 시작 시각(now())이 겹쳐 "다시 바뀜"을 놓치지 않게
     */
    public void markPending(String sku) {
        jdbcTemplate.update("""
                INSERT INTO item_sync_pending (sku, attempt_count, next_attempt_at, last_error, created_at, updated_at)
                VALUES (:sku, 0, now() + interval '1 minute', NULL, now(), clock_timestamp())
                ON CONFLICT (sku) DO UPDATE SET
                    attempt_count = 0, next_attempt_at = now() + interval '1 minute', last_error = NULL,
                    updated_at = clock_timestamp()""",
                new MapSqlParameterSource("sku", sku));
    }

    /** 보내기 전에 읽어 두는 "바뀜 기록 시각". 없으면 이미 다른 보내기가 끝낸 것 */
    public Optional<OffsetDateTime> findMarkedAt(String sku) {
        return jdbcTemplate.query("SELECT updated_at FROM item_sync_pending WHERE sku = :sku",
                        new MapSqlParameterSource("sku", sku), (rs, row) -> rs.getObject(1, OffsetDateTime.class))
                .stream().findFirst();
    }

    /**
     * 보내기 성공 뒤: 보내기 전에 읽은 기록 시각 그대로일 때만 지운다. 그사이 부품이 또 바뀌었으면 남겨서 다음에 다시 보낸다.
     * 바뀜을 기록 중인(커밋 전) 트랜잭션이 있으면 그 행 잠금을 기다렸다가 바뀐 값으로 다시 비교한다
     */
    public boolean deleteIfUnchanged(String sku, OffsetDateTime markedAt) {
        return jdbcTemplate.update("DELETE FROM item_sync_pending WHERE sku = :sku AND updated_at = :markedAt",
                new MapSqlParameterSource("sku", sku).addValue("markedAt", markedAt)) > 0;
    }

    /**
     * 보내기 실패: 시도 횟수 +1, 다음 시도는 2^(이전 횟수)분 뒤(최대 10분). 오류 메시지는 500자까지.
     * 지수를 먼저 4로 자른다: power(2, 1024)는 float8 범위를 넘어 오류가 나고, 바깥 LEAST로는 막지 못한다(PR #20 리뷰).
     * 보내기 전에 읽은 기록 시각과 같을 때만 남긴다: 그사이 부품이 또 바뀌었으면 이 실패는 옛 값의 것이라,
     * 새 바뀜의 시도 횟수·다음 시각·오류를 건드리지 않는다(새 바뀜은 자기 보내기나 재시도가 처리, PR #20 재리뷰)
     */
    public void recordFailure(String sku, OffsetDateTime markedAt, String error) {
        String message = (error == null) ? null : (error.length() > 500 ? error.substring(0, 500) : error);
        jdbcTemplate.update("""
                UPDATE item_sync_pending SET
                    attempt_count = attempt_count + 1,
                    next_attempt_at = now() + LEAST(power(2, LEAST(attempt_count, :maxExponent)), :maxBackoff) * interval '1 minute',
                    last_error = :error
                WHERE sku = :sku AND updated_at = :markedAt""",
                new MapSqlParameterSource("sku", sku).addValue("markedAt", markedAt).addValue("error", message)
                        .addValue("maxBackoff", MAX_BACKOFF_MINUTES).addValue("maxExponent", MAX_BACKOFF_EXPONENT));
    }

    /** 다음 시도 시각이 지난 SKU (오래 기다린 순) */
    public List<String> findDue(int limit) {
        return jdbcTemplate.queryForList("""
                SELECT sku FROM item_sync_pending WHERE next_attempt_at <= now()
                ORDER BY next_attempt_at, sku LIMIT :limit""",
                new MapSqlParameterSource("limit", limit), String.class);
    }
}

package com.skuad.item.global.seed;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.Resource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 부품 마스터 시드 적재 (ERD §7 순서 1, 모든 프로파일).
 * Flyway는 스키마만 만들고 데이터는 여기서 넣는다. 이미 있는 SKU는 건너뛰므로 몇 번 재기동해도 결과가 같다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "item.seed", name = "enabled", havingValue = "true")
public class ItemSeedRunner implements ApplicationRunner {

    private static final String HEADER = "sku,name,category,unit,safety_stock,unit_price,active";
    private static final String INSERT_SQL = """
            INSERT INTO item (sku, name, category, unit, safety_stock, unit_price, active)
            VALUES (?, ?, ?, CAST(? AS item_unit), ?, ?, ?)
            ON CONFLICT (sku) DO NOTHING
            """;

    private final JdbcTemplate jdbcTemplate;

    @Value("${item.seed.location}")
    private Resource seedFile;

    @Override
    @Transactional
    public void run(ApplicationArguments args) throws IOException {
        List<Object[]> rows = readRows();
        int inserted = 0;
        for (int count : jdbcTemplate.batchUpdate(INSERT_SQL, rows)) {
            inserted += Math.max(count, 0);
        }
        log.info("부품 시드: CSV {}건 중 신규 {}건 적재, {}건은 이미 있어 건너뜀", rows.size(), inserted, rows.size() - inserted);
    }

    private List<Object[]> readRows() throws IOException {
        List<Object[]> rows = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(seedFile.getInputStream(), StandardCharsets.UTF_8))) {
            String header = reader.readLine();
            if (header == null || !HEADER.equals(header.strip().replace("﻿", ""))) {
                throw new IllegalStateException("부품 시드 CSV 머리글이 예상과 다름: " + header);
            }
            String line;
            int lineNo = 1;
            while ((line = reader.readLine()) != null) {
                lineNo++;
                if (line.isBlank()) {
                    continue;
                }
                String[] c = line.split(",", -1);
                if (c.length != 7) {
                    throw new IllegalStateException("부품 시드 CSV " + lineNo + "행 칸 수가 7이 아님: " + line);
                }
                rows.add(new Object[] {
                        c[0].strip(), c[1].strip(), c[2].strip(), c[3].strip(),
                        Integer.parseInt(c[4].strip()), Integer.parseInt(c[5].strip()),
                        Boolean.parseBoolean(c[6].strip())
                });
            }
        }
        return rows;
    }
}

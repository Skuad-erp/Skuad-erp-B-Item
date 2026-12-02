package com.skuad.item.global.seed;

import static org.assertj.core.api.Assertions.assertThat;

import com.skuad.item.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("dev")
@Import(TestcontainersConfiguration.class)
class ItemSeedRunnerTest {

    @Autowired
    JdbcTemplate jdbcTemplate;

    @Autowired
    ItemSeedRunner itemSeedRunner;

    @Test
    void 기동하면_부품_42종이_적재되고_비활성은_2종이다() {
        assertThat(count("SELECT count(*) FROM item")).isEqualTo(42);
        assertThat(count("SELECT count(*) FROM item WHERE NOT active")).isEqualTo(2);
    }

    @Test
    void 시드_값이_CSV와_같다() {
        var row = jdbcTemplate.queryForMap(
                "SELECT name, category, unit::text AS unit, safety_stock, unit_price, active FROM item WHERE sku = ?",
                "ENG-OIL-5W30-1L");
        assertThat(row).containsEntry("name", "엔진오일 5W-30 1L")
                .containsEntry("category", "엔진/오일")
                .containsEntry("unit", "EA")
                .containsEntry("safety_stock", 50)
                .containsEntry("unit_price", 8500)
                .containsEntry("active", true);
    }

    @Test
    void 다시_실행해도_중복되거나_수정된_값을_덮어쓰지_않는다() throws Exception {
        jdbcTemplate.update("UPDATE item SET unit_price = 9000 WHERE sku = 'ENG-OIL-5W30-1L'");
        try {
            itemSeedRunner.run(new DefaultApplicationArguments());

            assertThat(count("SELECT count(*) FROM item")).isEqualTo(42);
            assertThat(count("SELECT unit_price FROM item WHERE sku = 'ENG-OIL-5W30-1L'")).isEqualTo(9000);
        } finally {
            jdbcTemplate.update("UPDATE item SET unit_price = 8500 WHERE sku = 'ENG-OIL-5W30-1L'");
        }
    }

    private Integer count(String sql) {
        return jdbcTemplate.queryForObject(sql, Integer.class);
    }
}

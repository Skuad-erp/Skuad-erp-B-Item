package com.skuad.item.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import com.skuad.item.TestcontainersConfiguration;
import com.skuad.item.domain.Item;
import com.skuad.item.domain.ItemUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest
@ActiveProfiles("dev")
@Import(TestcontainersConfiguration.class)
class ItemRepositoryTest {

    @Autowired
    ItemRepository itemRepository;

    @Test
    void SKU_목록으로_한_번에_찾고_SKU_오름차순으로_돌려준다() {
        List<Item> items = itemRepository.findAllBySkuInOrderBySkuAsc(
                List.of("ENG-OIL-5W30-1L", "NO-SUCH-SKU", "BRK-PAD-FR-001"));

        assertThat(items).extracting(Item::getSku)
                .containsExactly("BRK-PAD-FR-001", "ENG-OIL-5W30-1L");

        Item oil = items.get(1);
        assertThat(oil.getUnit()).isEqualTo(ItemUnit.EA);
        assertThat(oil.getUnitPrice()).isEqualTo(8500);
        assertThat(oil.getSafetyStock()).isEqualTo(50);
        assertThat(oil.isActive()).isTrue();
        assertThat(oil.getUpdatedAt()).isNotNull();
    }
}

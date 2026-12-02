package com.skuad.item.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import com.skuad.item.dto.ItemLookupResponse;
import com.skuad.item.global.error.BusinessException;
import com.skuad.item.global.error.CommonErrorCode;
import com.skuad.item.repository.ItemRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** 스프링·DB 없이 서비스 로직만 검사하는 단위 테스트 (NFR-09) */
@ExtendWith(MockitoExtension.class)
class ItemLookupServiceTest {

    @Mock
    ItemRepository itemRepository;

    @InjectMocks
    ItemLookupService itemLookupService;

    @Test
    void 정규화하고_중복을_합친_SKU로_한_번만_조회한다() {
        given(itemRepository.findAllBySkuInOrderBySkuAsc(anyCollection())).willReturn(List.of());

        ItemLookupResponse response = itemLookupService.lookup(List.of(" b-2 ", "A-1", "a-1"));

        verify(itemRepository).findAllBySkuInOrderBySkuAsc(new TreeSet<>(Set.of("A-1", "B-2")));
        assertThat(response.items()).isEmpty();
        assertThat(response.missingSkus()).containsExactly("A-1", "B-2");
    }

    @Test
    void 형식이_틀리면_DB를_조회하지_않고_VALIDATION_ERROR() {
        assertThatThrownBy(() -> itemLookupService.lookup(List.of("OK-1", "bad sku")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(CommonErrorCode.VALIDATION_ERROR);

        verifyNoInteractions(itemRepository);
    }
}

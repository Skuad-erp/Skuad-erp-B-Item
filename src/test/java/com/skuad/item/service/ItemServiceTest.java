package com.skuad.item.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import java.sql.SQLException;
import java.util.Optional;

import com.skuad.item.domain.Item;
import com.skuad.item.domain.ItemErrorCode;
import com.skuad.item.dto.ItemCreateRequest;
import com.skuad.item.global.error.BusinessException;
import com.skuad.item.repository.ItemRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

/** 스프링·DB 없이 등록·상세 서비스 규칙만 검사하는 단위 테스트. 실제 DB로는 만들기 어려운 동시 등록 경로를 여기서 확인한다. */
@ExtendWith(MockitoExtension.class)
class ItemServiceTest {

    @Mock
    ItemRepository itemRepository;

    @Mock
    ItemSnapshotSync itemSnapshotSync;

    @InjectMocks
    ItemService itemService;

    @Test
    void 먼저_조회에서_SKU가_있으면_저장하지_않고_ITEM_SKU_DUPLICATED() {
        given(itemRepository.existsBySku("TEST-1")).willReturn(true);

        assertThatThrownBy(() -> itemService.create(request("TEST-1")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ItemErrorCode.ITEM_SKU_DUPLICATED);

        verify(itemRepository, never()).saveAndFlush(any());
        verify(itemSnapshotSync, never()).markChanged(any());
    }

    @Test
    void 동시_등록으로_SKU_유일_제약에_걸려도_ITEM_SKU_DUPLICATED() {
        given(itemRepository.existsBySku("TEST-1")).willReturn(false);
        given(itemRepository.saveAndFlush(any(Item.class))).willThrow(integrityViolation("uk_item_sku"));

        assertThatThrownBy(() -> itemService.create(request("TEST-1")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ItemErrorCode.ITEM_SKU_DUPLICATED);
        verify(itemSnapshotSync, never()).markChanged(any());   // 저장 실패면 사본 보내기 기록도 없음
    }

    @Test
    void SKU가_아닌_다른_제약_위반은_바꾸지_않고_그대로_던진다() {
        DataIntegrityViolationException otherViolation = integrityViolation("ck_item_name");
        given(itemRepository.existsBySku("TEST-1")).willReturn(false);
        given(itemRepository.saveAndFlush(any(Item.class))).willThrow(otherViolation);

        Throwable thrown = catchThrowable(() -> itemService.create(request("TEST-1")));

        assertThat(thrown).isSameAs(otherViolation);
    }

    @Test
    void 상세는_SKU를_정규화해서_찾고_없으면_ITEM_NOT_FOUND() {
        given(itemRepository.findBySku("TEST-1")).willReturn(Optional.empty());

        assertThatThrownBy(() -> itemService.getDetail(" test-1 "))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ItemErrorCode.ITEM_NOT_FOUND);

        verify(itemRepository).findBySku("TEST-1");
    }

    private static ItemCreateRequest request(String sku) {
        return new ItemCreateRequest(sku, "테스트 부품", "브레이크", "EA", 1000, 5, null);
    }

    /** DB 제약 위반 때 Spring이 던지는 예외를 같은 모양으로 만든다 (원인에 Hibernate 예외와 제약 이름) */
    private static DataIntegrityViolationException integrityViolation(String constraintName) {
        return new DataIntegrityViolationException("제약 위반",
                new ConstraintViolationException("제약 위반", new SQLException(), constraintName));
    }
}

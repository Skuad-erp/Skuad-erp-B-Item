package com.skuad.item.domain;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.SourceType;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "item")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Item {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 50, updatable = false)
    private String sku;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 50)
    private String category;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(nullable = false, updatable = false)
    private ItemUnit unit;

    @Column(nullable = false)
    private int unitPrice;

    @Column(nullable = false)
    private int safetyStock;

    @Column(length = 500)
    private String description;

    @Column(nullable = false)
    private boolean active;

    @Version
    private long version;

    /** 등록 시각. INSERT 때 DB 현재 시각으로 채우고, 저장 직후 엔티티에도 그 값이 들어온다. */
    @CreationTimestamp(source = SourceType.DB)
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    /** 수정 시각. INSERT·UPDATE 때마다 DB 현재 시각으로 바뀐다. */
    @UpdateTimestamp(source = SourceType.DB)
    @Column(nullable = false)
    private Instant updatedAt;

    // 생성 메서드
    /** 신규 부품 (FR-IT-01). 항상 활성으로 만든다. 값 검증은 요청 DTO에서 끝난 상태로 받는다. */
    public static Item create(String sku, String name, String category, ItemUnit unit,
                              int unitPrice, int safetyStock, String description) {
        Item item = new Item();
        item.sku = sku;
        item.name = name;
        item.category = category;
        item.unit = unit;
        item.unitPrice = unitPrice;
        item.safetyStock = safetyStock;
        item.description = description;
        item.active = true;
        return item;
    }

    // 수정 메서드 (IT-API-04·05). SKU·단위는 바꾸는 메서드를 두지 않는다(D-06, 컬럼도 updatable = false)
    public void rename(String name) {
        this.name = name;
    }

    public void changeCategory(String category) {
        this.category = category;
    }

    /** 단가는 덮어쓰고 이력은 남기지 않는다. 이미 만든 PO·SO는 주문 때 저장한 단가를 쓴다(FR-IT-05) */
    public void changeUnitPrice(int unitPrice) {
        this.unitPrice = unitPrice;
    }

    public void changeSafetyStock(int safetyStock) {
        this.safetyStock = safetyStock;
    }

    public void changeDescription(String description) {
        this.description = description;
    }

    /** 비활성화·재활성화(FR-IT-06). 재고가 남았거나 진행 중인 PO·SO에 있어도 허용한다(D-08) */
    public void changeActive(boolean active) {
        this.active = active;
    }
}

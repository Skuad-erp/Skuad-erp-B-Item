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
}

package com.skuad.item.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.skuad.item.domain.Item;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

public interface ItemRepository extends JpaRepository<Item, Long>, JpaSpecificationExecutor<Item> {

    List<Item> findAllBySkuInOrderBySkuAsc(Collection<String> skus);

    boolean existsBySku(String sku); // JPA가 메서드 이름을 읽고 SQL 만들어줌

    Optional<Item> findBySku(String sku); // Optional<Item> << 없을 수도 있다는 걸 타입으로 드러냄

    /** IT-API-06 분류 목록: 등록된 분류 값(비활성 부품 포함), 가나다순 */
    @Query("select distinct i.category from Item i order by i.category")
    List<String> findDistinctCategories();

    /** IT-API-07 활성 부품 수 */
    long countByActiveTrue();
}

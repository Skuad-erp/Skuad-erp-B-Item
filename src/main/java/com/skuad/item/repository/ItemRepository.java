package com.skuad.item.repository;

import java.util.Collection;
import java.util.List;

import com.skuad.item.domain.Item;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ItemRepository extends JpaRepository<Item, Long> {

    List<Item> findAllBySkuInOrderBySkuAsc(Collection<String> skus);
}

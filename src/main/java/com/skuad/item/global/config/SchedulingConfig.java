package com.skuad.item.global.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** @Scheduled 작업을 켠다: 부품 사본 보내기 재시도(ItemSnapshotSync.retryDue) */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}

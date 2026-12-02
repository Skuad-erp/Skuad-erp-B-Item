-- item-service / item_db — Flyway V1 (PostgreSQL 17)
-- 기준: 팀 확정 요구사항(2026-11-26), Item·Inventory ERD v0.3

CREATE TYPE item_unit AS ENUM ('EA', 'SET', 'L', 'BOX');

-- 부품 마스터 (FR-IT-01~08)
CREATE TABLE item (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    sku           VARCHAR(50)  NOT NULL,
    name          VARCHAR(100) NOT NULL,
    category      VARCHAR(50)  NOT NULL,
    unit          item_unit    NOT NULL,
    unit_price    INTEGER      NOT NULL,
    safety_stock  INTEGER      NOT NULL DEFAULT 0,
    description   VARCHAR(500),
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    version       BIGINT       NOT NULL DEFAULT 0,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uk_item_sku    UNIQUE (sku),
    CONSTRAINT ck_item_sku    CHECK (sku ~ '^[A-Z0-9-]{1,50}$'),
    CONSTRAINT ck_item_name   CHECK (char_length(btrim(name)) BETWEEN 1 AND 100),
    CONSTRAINT ck_item_cat    CHECK (char_length(btrim(category)) >= 1),
    CONSTRAINT ck_item_price  CHECK (unit_price >= 0),
    CONSTRAINT ck_item_safety CHECK (safety_stock >= 0)
);
CREATE INDEX idx_item_active_name ON item (active, name);
CREATE INDEX idx_item_category    ON item (category);
CREATE INDEX idx_item_updated_at  ON item (updated_at);

-- Inventory 부품 사본 동기화 보류 (FR-IT-11, 결정: 보류 테이블 + 주기 재시도)
-- 부품 변경과 같은 트랜잭션에서 UPSERT, 스케줄러가 보낸 뒤 성공하면 삭제
CREATE TABLE item_sync_pending (
    sku              VARCHAR(50)  PRIMARY KEY REFERENCES item (sku),
    attempt_count    INTEGER      NOT NULL DEFAULT 0,
    next_attempt_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_error       VARCHAR(500),
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_sync_attempt CHECK (attempt_count >= 0)
);
CREATE INDEX idx_sync_next ON item_sync_pending (next_attempt_at);

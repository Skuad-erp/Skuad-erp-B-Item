-- 부품명·분류 정렬을 코드 순서(가나다·ABC)로 맞춘다.
-- DB 기본 정렬 규칙(en_US.utf8)은 한글을 제대로 정렬하지 못해 "부품명 오름차순"이 뒤섞인다.
ALTER TABLE item ALTER COLUMN name TYPE VARCHAR(100) COLLATE "C";
ALTER TABLE item ALTER COLUMN category TYPE VARCHAR(50) COLLATE "C";

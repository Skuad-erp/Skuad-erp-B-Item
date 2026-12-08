-- 부품명·분류 정렬을 코드 순서(가나다·ABC)로 맞춘다.
-- DB 기본 정렬 규칙(en_US.utf8)은 한글을 제대로 정렬하지 못해 "부품명 오름차순"이 뒤섞인다.
-- pg_c_utf8(PostgreSQL 17 내장): 정렬은 "C"와 같은 코드 순서, lower()는 유니코드 규칙(É → é).
-- "C"를 쓰면 lower()가 ASCII만 바꿔 대소문자 무시 검색이 비ASCII 문자에서 깨진다.
ALTER TABLE item ALTER COLUMN name TYPE VARCHAR(100) COLLATE pg_c_utf8;
ALTER TABLE item ALTER COLUMN category TYPE VARCHAR(50) COLLATE pg_c_utf8;

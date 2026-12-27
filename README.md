# SKUad ERP Item

현대 파츠 통합 부품 ERP에서 **부품 마스터**(SKU, 이름, 분류, 단위, 단가, 기본 안전재고, 활성 여부)를 관리하는 백엔드 서비스입니다.
다른 서비스가 쓰는 부품 정보의 원본은 모두 Item에 있습니다.

- 관련 레포: [Infra(Gateway, Compose)](https://github.com/Skuad-erp/Skuad-erp-B-Infra), [User/Auth](https://github.com/Skuad-erp/Skuad-erp-B-User-auth), [Inventory](https://github.com/Skuad-erp/Skuad-erp-B-Inventory), [Procurement](https://github.com/Skuad-erp/Skuad-erp-B-Procurement), [Sales](https://github.com/Skuad-erp/Skuad-erp-B-Sales), [웹](https://github.com/Skuad-erp/Skuad-erp-web), [모바일](https://github.com/Skuad-erp/Skuad-erp-mobile)

## 기술 스택

| 분야 | 사용 기술 |
| --- | --- |
| 언어, 프레임워크 | Java 17, Spring Boot 4.2 |
| DB | PostgreSQL 17, Spring Data JPA, Flyway |
| 인증 | Spring Security (OAuth2 Resource Server, Client) |
| 테스트 | JUnit, Testcontainers |
| 배포 | Docker, GitHub Actions, GHCR |

## API

### 화면용 API

Gateway를 거쳐 웹과 모바일이 호출합니다. 사용자 Access 토큰이 필요합니다.

| 메서드 | 경로 | 설명 | 권한 |
| --- | --- | --- | --- |
| GET | `/api/items` | 부품 목록 (검색, 분류·상태 필터, 정렬, 페이지) | 전원 |
| GET | `/api/items/{sku}` | 부품 상세 | 전원 |
| GET | `/api/items/categories` | 분류 목록 | 전원 |
| GET | `/api/items/active-count` | 활성 부품 수 | 본사 |
| POST | `/api/items` | 부품 등록 | 본사 |
| PATCH | `/api/items/{sku}` | 부품 수정 (보낸 항목만 변경, `version` 필수) | 본사 |
| PATCH | `/api/items/{sku}/activation` | 활성, 비활성 전환 | 본사 |

- 본사: `ADMIN`, `HQ_MANAGER`, `HQ_STAFF`
- 목록 기본값: 활성 부품만, 부품명 오름차순, 1페이지 20건 (`size`는 10, 20, 50)

### 내부 API

다른 백엔드 서비스만 호출합니다. 서비스 토큰이 필요하고 Gateway에는 공개하지 않습니다.

| 메서드 | 경로 | 설명 | 허용된 호출자 |
| --- | --- | --- | --- |
| POST | `/internal/items/lookup` | SKU 1~100개 일괄 조회, 없는 SKU는 `missingSkus`로 응답 | procurement, sales, inventory |
| GET | `/internal/items` | 전체 부품 목록 (비활성 포함) | inventory |

### 응답 형식

```json
{ "success": true, "data": { }, "error": null }
```

```json
{
  "success": false,
  "data": null,
  "error": {
    "code": "ITEM_VERSION_CONFLICT",
    "message": "다른 사용자가 먼저 수정했습니다. 최신 정보를 다시 불러와 주세요.",
    "details": { "currentVersion": 3 }
  }
}
```

| 코드 | 상태 | 상황 |
| --- | --- | --- |
| `ITEM_NOT_FOUND` | 404 | 없는 부품 |
| `ITEM_SKU_DUPLICATED` | 400 | 이미 사용 중인 SKU |
| `ITEM_VERSION_CONFLICT` | 409 | 다른 사용자가 먼저 수정함 |
| `IMMUTABLE_FIELD` | 400 | SKU나 단위를 바꾸려고 함 |
| `VALIDATION_ERROR` | 400 | 입력값 오류, `details`에 항목별 안내 |

## 주요 동작

### 부품 관리 규칙

- **SKU와 단위는 바꿀 수 없습니다.** 재고와 주문이 SKU로 부품을 가리키고, 단위가 바뀌면 이미 쌓인 수량의 뜻이 달라지기 때문입니다.
- **SKU는 저장 전에 정리합니다.** 앞뒤 공백을 지우고 대문자로 바꾸며 영문, 숫자, 하이픈만 1~50자 받습니다.
- **SKU 중복은 두 번 막습니다.** 먼저 조회해서 거절하고, 동시에 등록된 경우는 DB 유일 제약이 막습니다.
- **부품은 삭제하지 않고 비활성으로 바꿉니다.** 재고나 진행 중인 주문이 있어도 바꿀 수 있고, 지난 주문과 이력은 그대로 남습니다.

### 동시에 수정할 때

두 사람이 같은 부품을 열어 두고 저장하면 나중에 저장한 값이 앞의 수정을 덮어쓸 수 있습니다.
화면에서 본 `version`을 함께 받아 지금 값과 다르면 409로 거절하고, 최신 정보를 다시 불러오게 합니다.

### 부품 사본 보내기

Inventory는 재고 화면과 이력 검색에 쓰려고 부품 정보의 사본을 갖고 있습니다. Item은 부품이 바뀔 때마다 사본에 필요한 최신 값을 보냅니다.

```mermaid
flowchart LR
    A[부품 저장] --> B[보류 기록 저장]
    B --> C{커밋}
    C --> D[Inventory로 전송]
    D -->|성공| E[보류 기록 삭제]
    D -->|실패| F[보류 기록 유지]
    F -->|1분마다 확인해 재시도| D
```

- **부품과 보류 기록을 한 트랜잭션으로 저장합니다.** 전송 전에 서버가 꺼져도 보낼 일이 남습니다.
- **전송은 커밋 뒤 별도 스레드에서 합니다.** Inventory가 느리거나 꺼져 있어도 부품 저장은 끝납니다.
- **실패하면 최소 1, 2, 4, 8분, 이후 10분을 기다렸다가 성공할 때까지 다시 보냅니다.** 1분마다 확인하므로 실제 간격은 조금 더 길 수 있습니다.
- **늦게 도착한 옛 값은 반영되지 않습니다.** 수정 시각을 함께 보내고, Inventory는 더 최신일 때만 사본을 바꿉니다.
- **처음 실행할 때 넣는 부품 42종은 보내지 않습니다.** Inventory도 같은 초기 데이터를 넣고, 시작할 때 Item의 전체 목록과 맞춥니다.

### 인증과 권한

- 사용자 토큰과 서비스 토큰을 따로 검증합니다. 사용자 토큰으로 내부 API를 부르거나 그 반대로 부르면 401입니다.
- 토큰이 유효해도 역할이나 호출 서비스가 허용되지 않으면 403입니다.
- 권한 규칙을 등록하지 않은 API는 기본으로 막습니다. 화면용 API에서 없는 주소는 404, 지원하지 않는 메서드는 405로 답합니다.

## 로컬 실행

JDK 17과 Docker가 필요합니다. 아래 명령은 이 레포의 최상위 폴더에서 실행합니다.

```bash
docker compose up -d --wait
SPRING_PROFILES_ACTIVE=dev ./gradlew bootRun
```

- DB: `localhost:5433`, 이름 `item_db`
- 처음 실행하면 Flyway가 테이블을 만들고 부품 42종을 넣습니다. 다시 실행해도 이미 있는 SKU는 건너뜁니다.
- 기동 확인: [http://localhost:8080/actuator/health](http://localhost:8080/actuator/health)
- 8080 포트를 이미 쓰고 있으면 `SERVER_PORT=8081`처럼 바꿔 실행합니다.

```bash
curl "http://localhost:8080/api/items?keyword=ENG-OIL&size=10"
```

> `dev` 프로필은 로컬 개발용이라 **인증 없이 모든 요청을 허용**합니다. 배포 환경에서는 켜지 않습니다.
> Inventory로 사본을 보내는 기능도 꺼져 있어 보류 기록만 남습니다.

종료할 때는 `docker compose down`, DB 데이터까지 지울 때는 `docker compose down -v`를 실행합니다.
전체 서비스를 함께 실행하는 방법은 [Infra README](https://github.com/Skuad-erp/Skuad-erp-B-Infra#readme)에 있습니다.

## 환경변수

`dev` 프로필이 아닐 때 필요합니다. 예시는 [.env.example](.env.example)에 있습니다.

| 환경변수 | 설명 | 기본값 |
| --- | --- | --- |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | DB 접속 정보 | 없음, 필수 |
| `AUTH_ISSUER_URI` | 토큰 발급자, 토큰의 `iss`와 같아야 함 | `http://user-auth:8080` |
| `AUTH_JWKS_URI` | 토큰 서명을 확인할 공개키 주소 | `http://user-auth:8080/oauth2/jwks` |
| `AUTH_TOKEN_URI` | 서비스 토큰 발급 주소 | `http://user-auth:8080/internal/oauth2/token` |
| `ITEM_CLIENT_ID` | 서비스 토큰을 받을 때 쓰는 이름 | `item` |
| `ITEM_CLIENT_SECRET` | 서비스 토큰을 받을 때 쓰는 비밀값, User/Auth와 같은 값 | 빈 값 |
| `INVENTORY_BASE_URL` | Inventory 주소 | `http://inventory:8080` |
| `INVENTORY_SYNC_ENABLED` | 부품 사본 보내기 여부 | `true` (`dev`는 `false`) |

- `ITEM_CLIENT_SECRET`이 없으면 서비스는 실행되지만 사본 보내기가 실패해 보류 기록에 남습니다.
- 비밀번호와 비밀값은 Git에 올리지 않습니다.

## 테스트

```bash
./gradlew build
```

테스트 87개를 실행합니다. Testcontainers가 PostgreSQL 17을 직접 띄우므로 Docker만 켜져 있으면 됩니다.

## 배포

| 시점 | 실행 내용 |
| --- | --- |
| main으로 가는 PR | 빌드, 테스트, Docker 이미지 빌드 확인 |
| main 머지 | 빌드, 테스트 → 커밋 SHA 태그로 GHCR에 이미지 발행 → EC2 자동 배포 |

워크플로는 [.github/workflows/ci.yaml](.github/workflows/ci.yaml)에 있습니다.

## 폴더 구조

```text
src/main/java/com/skuad/item
├── controller   화면용 API, 내부 API
├── service      부품 관리, 내부 조회, 사본 보내기
├── repository   DB 접근, 검색 조건, 보류 기록
├── domain       부품 엔티티, 단위, 오류 코드
├── dto          요청과 응답
├── client       Inventory 호출
└── global       보안, 예외 처리, 공통 응답, 부품 시드

src/main/resources
├── db/migration   Flyway 마이그레이션
└── seed           부품 초기 데이터 (CSV)
```

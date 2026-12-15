# DealRush: 타임딜 커머스 API 부하 테스트와 성능 개선

타임딜 이벤트가 열리면 트래픽이 짧은 시간에 몰립니다. 이 상황을 가정해 Spring Boot API 서버를 만들고, **k6로 직접 부하를 걸어 병목 4가지를 찾은 뒤, 원인을 지표로 확인하고 고쳐서 같은 조건에서 다시 측정**했습니다.

![결과 요약](docs/images/fig-summary.png)

| 문제 | 개선 전 | 개선 후 | 핵심 해결책 |
|---|---:|---:|---|
| 상품 목록 API (50 VU) | 2.15 TPS · p95 29.4초 · 에러 4.95% | **1,826 TPS · p95 70.9ms · 에러 0%** | 복합 인덱스, DTO 프로젝션 + JOIN(N+1 제거), 커서 페이징 |
| 인기 상품 API (50 VU) | 1.8 TPS · p95 30.0초 | **7,025 TPS · p95 12.3ms** | 커버링 인덱스, Redis 캐시(refresh-ahead), 스탬피드 방지 락 |
| 선착순 쿠폰 1,000장 (5,000명 × 2회 클릭) | 6,088장 발급(중복 1,088) | **정확히 1,000장 · 중복 0** | 비관적 락(v2) → Redis Lua 원자 연산(v3, TPS 2.8배) |
| 주문 폭주 중 상품 조회 (주문 30건/s + 조회 100건/s) | p95 31.5초 · 요청 유실 3,856건 | **p95 4.2ms · 유실 0건** | 외부 PG 호출을 트랜잭션 밖으로, OSIV 끔, 타임아웃 + 보상 처리 |

- 상세 보고서: [docs/report.md](docs/report.md)
- 포트폴리오 요약: [PORTFOLIO.md](PORTFOLIO.md) · PDF 버전: [docs/portfolio.pdf](docs/portfolio.pdf)
- 모든 수치는 `load-test/results/` 의 k6 결과 파일에서 나온 값입니다 ([summary.md](load-test/results/summary.md)).

## 아키텍처

![아키텍처](docs/images/fig-architecture.png)

한 대의 서버(4 vCPU, 15 GB)에서 Docker Compose로 띄웠습니다. 컨테이너마다 CPU·메모리 한도를 걸어서(앱 1.5 vCPU / 1 GB, MySQL 1.5 vCPU / 2 GB) 작은 규모에서도 병목이 드러나게 했습니다. 개선 전(v1)과 개선 후(v2, v3) API는 같은 서버에 함께 띄워 두고, 같은 데이터와 같은 부하로 비교했습니다.

| 구분 | 사용 기술 |
|---|---|
| 애플리케이션 | Java 21, Spring Boot 4.1, Spring Data JPA (Hibernate 7), Flyway, RestClient |
| 저장소 | MySQL 8.4 (상품 100만, 주문 200만 건), Redis 7.4 |
| 부하 테스트 | k6 (VU 고정·도착률 고정 시나리오, 결과를 Prometheus remote write로 전송) |
| 모니터링 | Micrometer, Prometheus 3.5, Grafana 12.2, mysqld-exporter, 직접 만든 cgroup 컨테이너 exporter |
| 기타 | Docker Compose, Node.js Mock PG (결제 승인 300~700ms 지연) |

## 무엇을 했는가

### 1. 상품 목록: 풀 스캔, N+1, OFFSET 페이징 → 1,826 TPS

- **증상**: 50 VU에서 2.15 TPS, p95 29.4초. MySQL 컨테이너 CPU가 한도(1.5 vCPU)에 붙어 있는데 앱 CPU는 0.07.
- **원인**: `EXPLAIN ANALYZE`로 보니 100만 행 풀 스캔 + filesort(818ms). 요청 하나에 SQL이 23개 나감(목록 1 + COUNT 1 + 카테고리 1 + 판매자 20, N+1).
- **해결**: `(category_id, status, created_at)` 복합 인덱스로 쿼리 818ms → 0.33ms. 필요한 컬럼만 DTO로 JOIN 조회해 SQL 23개 → 1개. COUNT를 없애고 `(created_at, id)` 커서 페이징으로 바꿔 깊은 페이지(850페이지)도 674.7ms → 7.5ms.
- **결과**: 2.15 → 360.7 TPS(인덱스만) → **1,826 TPS**(v2). 병목이 MySQL에서 앱 CPU로 옮겨감.

### 2. 인기 상품: 매 요청 200만 행 집계 → Redis 캐시로 7,025 TPS

- **증상**: 50 VU에서 1.8 TPS. 최근 7일 결제 22만 건을 매 요청 GROUP BY.
- **해결**: 커버링 인덱스로 집계 873ms → 399ms(그래도 부족). 1분 늦어도 되는 데이터라 Redis에 캐시하고, 스케줄러가 1분마다 미리 갱신(refresh-ahead). 캐시가 비었을 때 요청이 한꺼번에 DB로 몰리지 않도록 Redis `SET NX` 락을 잡은 요청 하나만 집계.
- **결과**: **7,025 TPS, p95 12.3ms**. 캐시를 비운 직후 200개 동시 요청에도 DB 집계는 1회(3번 반복 확인).

### 3. 선착순 쿠폰: 1,000장 한정에 6,088장 발급 → 정확히 1,000장

- **증상**: 5,000명이 두 번씩 클릭하면 6,088장 발급, 같은 사람 중복 1,088건. 발급 수 컬럼은 900(갱신 손실).
- **해결**: UNIQUE 제약만으로는 중복만 막히고 초과 발급은 여전(4,932장). 비관적 락(v2)으로 정합성 확보 후, Redis Lua 스크립트로 "중복 확인 → 수량 확인 → 발급"을 원자적으로 처리(v3). DB에는 당첨된 1,000건만 기록.
- **결과**: v2, v3 모두 **정확히 1,000장**. TPS는 v2 722 → v3 1,996(2만 명 기준 1,416 → 5,783).

### 4. 주문: 트랜잭션 안의 외부 결제 호출 → 커넥션 풀 고갈

- **증상**: 주문 30건/s가 들어오면 상관없는 상품 조회까지 p95 31.5초, 요청 3,856건 유실. Hikari 대기 191, Tomcat 스레드 200개 모두 사용 중.
- **원인**: `@Transactional` 안에서 PG를 호출해, 응답을 기다리는 300~700ms 동안 커넥션을 붙잡음. 커넥션 10개 ÷ 0.5초 = 이론상 초당 20건이 한계.
- **해결**: 트랜잭션을 "주문 생성 → (트랜잭션 없이) PG 호출 → 결제 완료"로 분리. 그런데 **분리만 해서는 그대로**(30.6초)였고, OSIV가 요청이 끝날 때까지 커넥션을 쥐고 있던 것이 두 번째 원인이었음. OSIV를 끄고, PG 타임아웃(연결 1초/응답 2초)과 실패 시 주문 취소·재고 복구(보상 트랜잭션)를 추가.
- **결과**: 조회 p95 **4.2ms**, 주문 p95 693.5ms, 에러·유실 0. PG가 1~4초로 느려져도 주문은 2초에서 끊고(실패 2,404건 모두 취소 처리) 조회 p95는 2.36ms 유지.

## 측정하면서 부딪힌 문제

- **부하가 걸리면 모니터링이 먼저 죽음**: Actuator가 서비스와 같은 Tomcat 스레드를 써서, 스레드 200개가 꽉 차자 Prometheus 수집이 81% 실패. 관리 포트를 8081로 분리하고 해당 테스트를 다시 측정.
- **서버 지표와 사용자 체감이 다름**: 서버의 `http.server.requests` p95는 3~4초인데 k6는 31.5초. Tomcat 작업 스레드를 기다리는 시간은 서버 타이머에 잡히지 않음. 그래서 판단은 클라이언트(k6) 지표 기준으로 하고, 서버 지표는 원인 분석용으로만 씀.
- **cAdvisor가 동작하지 않음**: 이 환경의 containerd 스냅샷터와 호환되지 않아 cgroup 파일을 직접 읽는 exporter(76줄)를 만들어 컨테이너 CPU를 수집.
- 그 밖에 시드 데이터 한글 깨짐(MySQL 클라이언트 문자셋), 환경 변수로 준 로거 이름이 소문자로 바뀌어 적용되지 않던 문제 등. 자세한 내용은 [보고서 7장](docs/report.md#7-측정하면서-부딪힌-문제)에 있습니다.

## 실행 방법

필요한 것: Docker (Compose 포함), JDK 21, Gradle 8.14 (또는 `app/gradlew`)

```bash
cd app && ./gradlew bootJar && cd ..
```

```bash
docker compose up -d --build
```

```bash
docker exec -i dealrush-mysql mysql -uroot -proot --default-character-set=utf8mb4 dealrush < infra/mysql/seed.sql
```

- API: http://localhost:8080 · 지표: http://localhost:8081/actuator/prometheus
- Grafana: http://localhost:3000 (첫 화면이 "DealRush 부하 테스트 모니터링" 대시보드) · Prometheus: http://localhost:9090
- 시드는 상품 100만, 주문 200만 건이라 몇 분 걸립니다.

### 부하 테스트 실행

```bash
./load-test/run.sh product-list 07-product-list-v2 VERSION=v2 VUS=50
```

- 시나리오: `product-list`, `popular`, `coupon`, `order` (`load-test/scenarios/`)
- 결과는 `load-test/results/<label>.txt`, `<label>.json` 에 저장되고, `python3 tools/summarize_results.py` 로 표를 다시 만들 수 있습니다.

### 개선 전 상태 재현

인덱스가 없는 상태와 OSIV가 켜진 상태는 환경 변수로 되돌립니다. Flyway는 앞으로만 적용되므로, 인덱스가 없는 상태는 DB 볼륨을 지우고 V1까지만 적용한 뒤 시드를 다시 넣어야 합니다.

```bash
docker compose down -v && FLYWAY_TARGET=1 docker compose up -d
```

```bash
JPA_OPEN_IN_VIEW=true docker compose up -d app
```

| 버전 | 엔드포인트 |
|---|---|
| 상품 목록 | `GET /api/v1/products?categoryId=&page=` (OFFSET) · `GET /api/v2/products?categoryId=&cursor=` (커서) |
| 인기 상품 | `GET /api/v1/products/popular` (매번 집계) · `GET /api/v2/products/popular` (캐시) |
| 쿠폰 발급 | `POST /api/v1\|v2\|v3/coupon-events/{id}/issue` (경쟁 조건 / 비관적 락 / Redis Lua) |
| 주문 | `POST /api/v1/orders` (트랜잭션 안에서 PG 호출) · `POST /api/v2/orders` (분리) |

## 디렉터리 구조

```
app/                      Spring Boot 애플리케이션 (v1 = 개선 전, v2·v3 = 개선 후)
  src/main/resources/db/migration/   Flyway: V1 스키마, V2 인덱스, V3 쿠폰 UNIQUE
infra/                    MySQL 설정·시드, Prometheus, Grafana 대시보드, 컨테이너 exporter
mock-pg/                  결제 대행사(PG) 모의 서버
load-test/scenarios/      k6 시나리오 4종
load-test/results/        테스트별 k6 결과, EXPLAIN 결과, 요약표
tools/                    결과 요약, 차트·그림 생성, Grafana 캡처 스크립트
docs/                     보고서, 포트폴리오 PDF, 이미지
```

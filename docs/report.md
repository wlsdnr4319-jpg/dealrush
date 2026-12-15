# DealRush 성능 개선 보고서

> 타임딜 커머스 API에 k6로 부하를 걸어 병목 4가지를 찾고, 원인을 지표로 확인한 뒤 고쳐서 같은 조건에서 다시 측정한 기록입니다. 본문의 수치는 모두 `load-test/results/` 에 남아 있는 k6 결과 파일과 Prometheus 지표에서 가져왔습니다.

![결과 요약](images/fig-summary.png)

## 목차

1. [개요](#1-개요)
2. [테스트 환경과 방법](#2-테스트-환경과-방법)
3. [병목 1: 상품 목록](#3-병목-1-상품-목록)
4. [병목 2: 인기 상품](#4-병목-2-인기-상품)
5. [병목 3: 선착순 쿠폰](#5-병목-3-선착순-쿠폰)
6. [병목 4: 주문과 외부 결제](#6-병목-4-주문과-외부-결제)
7. [측정하면서 부딪힌 문제](#7-측정하면서-부딪힌-문제)
8. [전체 결과](#8-전체-결과)
9. [한계와 다음 단계](#9-한계와-다음-단계)

---

## 1. 개요

### 배경

타임딜은 정해진 시각에 사용자가 한꺼번에 몰리는 서비스입니다. 평소에는 문제없던 코드도 이 순간에는 다음과 같은 일이 생깁니다.

- 목록·인기 상품처럼 **읽기가 많은 API** 가 DB를 다 써 버린다.
- 선착순 쿠폰처럼 **한정 수량** 을 여러 요청이 동시에 차감하다 수량이 틀어진다.
- 외부 결제처럼 **느린 의존성** 하나 때문에 상관없는 API까지 같이 멈춘다.

### 목표

1. 흔히 쓰는 방식(JPA 엔티티 조회, OFFSET 페이징, `@Transactional` 하나로 묶은 주문 처리)으로 API를 먼저 만들고(v1),
2. 부하를 걸어 **어디가, 왜** 막히는지 지표로 확인한 뒤,
3. 원인에 맞게 고치고(v2, v3) **같은 데이터·같은 부하로 다시 측정** 해 효과를 숫자로 남긴다.

v1과 v2/v3 API를 한 서버에 함께 두어, 비교할 때 코드 외의 조건이 달라지지 않게 했습니다.

---

## 2. 테스트 환경과 방법

### 2.1 환경

![아키텍처](images/fig-architecture.png)

| 항목 | 내용 |
|---|---|
| 호스트 | 4 vCPU, 15 GB 메모리 (k6를 포함한 모든 컨테이너가 한 대에서 동작) |
| API 서버 | Spring Boot 4.1.3, Java 21, Tomcat 스레드 200, HikariCP 커넥션 10, **1.5 vCPU / 1 GB** |
| MySQL | 8.4, 버퍼 풀 512 MB, **1.5 vCPU / 2 GB** |
| Redis | 7.4, 0.5 vCPU / 256 MB |
| Mock PG | Node.js, 결제 승인 응답에 300~700ms 지연 (관리 API로 조절 가능) |
| 모니터링 | Prometheus 3.5 (5초 수집), Grafana 12.2, mysqld-exporter, cgroup 컨테이너 exporter |

컨테이너마다 CPU 한도를 둔 이유는, 한도가 없으면 앱과 DB가 호스트 CPU를 서로 빼앗아 어느 쪽이 병목인지 흐려지기 때문입니다. 한도를 두면 "MySQL이 1.5 vCPU를 다 썼다"처럼 병목이 분명하게 보입니다.

### 2.2 데이터

| 테이블 | 건수 | 비고 |
|---|---:|---|
| category | 50 | |
| seller | 5,000 | |
| product | 1,000,000 | 카테고리당 약 2만 건, 판매 중(ON_SALE) 비율 90% |
| orders | 2,000,000 | 최근 60일에 분포, 최근 7일 결제 완료 약 22만 건 |
| coupon_event | 1 | 한정 수량 1,000장 |

시드는 `infra/mysql/seed.sql` 로 넣으며, 무작위 함수 대신 `MOD` 연산으로 값을 만들어 몇 번을 넣어도 같은 데이터가 나옵니다.

### 2.3 시나리오

| 시나리오 | 부하 모델 | 내용 |
|---|---|---|
| `product-list` | VU 50 (20초 증가 → 90초 유지 → 10초 감소) | 무작위 카테고리를 골라 5페이지 연속 조회 |
| `popular` | VU 50 (같은 단계) | 인기 상품 TOP 10 조회 |
| `coupon` | VU 200, 사용자 5,000명(또는 2만 명) | 사용자마다 발급 요청 **2개를 동시에** 보냄(더블 클릭) |
| `order` | 도착률 고정: 주문 30건/s + 상품 조회 100건/s, 2분 | 결제가 포함된 주문과 상관없는 조회를 함께 흘림 |

주문 시나리오는 VU 수가 아니라 **초당 도착 건수를 고정** 했습니다. VU 고정 방식은 서버가 느려지면 요청도 덜 보내서 문제가 가려지는데, 실제 사용자는 서버가 느려도 계속 들어오기 때문입니다. 서버가 따라가지 못하면 k6가 보내지 못한 요청이 "유실(dropped)"로 집계됩니다.

### 2.4 측정 원칙

- **판단은 k6(클라이언트) 지표로 합니다.** 서버 지표는 요청이 작업 스레드에 들어간 뒤부터만 재기 때문에 대기 시간을 놓칩니다([7.2](#72-서버-지표와-사용자-체감이-다르다)).
- 테스트는 한 번에 하나씩 돌리고, `run.sh` 가 **이전 테스트의 남은 요청이 다 끝나(활성 DB 커넥션 0) 다음 테스트를 시작** 합니다.
- 결과 원본(`<label>.txt`, `<label>.json`)과 시작·종료 시각(`runs.csv`)을 저장하고, 요약표와 차트는 스크립트로 다시 만들 수 있게 했습니다.

### 2.5 관측 도구

- **Grafana 대시보드** (20개 패널, 코드로 생성): 처리량, p95, 상태 코드, 요청당 SQL 수, HikariCP, Tomcat 스레드, 컨테이너 CPU, MySQL 읽은 행 수, k6 응답시간.
- **요청당 SQL 개수 측정**: Hibernate `StatementInspector` 로 SQL이 나갈 때마다 요청 단위 카운터를 올리고, 응답 헤더 `X-Query-Count` 와 지표 `app_db_queries_per_request` 로 내보냈습니다. N+1을 로그를 뒤지지 않고 숫자로 확인할 수 있습니다.

```java
public class QueryCountInspector implements StatementInspector {
    @Override
    public String inspect(String sql) {
        QueryCounter.increment();   // 요청 스레드의 ThreadLocal 카운터
        return sql;
    }
}
```

---

## 3. 병목 1: 상품 목록

![상품 목록 결과](images/chart-product-list.png)

### 3.1 증상

| 지표 | v1 (개선 전) |
|---|---|
| 처리량 | **2.15 TPS** (2분간 323건) |
| p95 / p99 | 29.4초 / 30.0초 |
| 에러율 | 4.95% (커넥션 획득 30초 초과 → 503) |
| 컨테이너 CPU | MySQL **1.49 / 1.5 vCPU**, 앱 0.07 vCPU |
| HikariCP | 사용 중 10/10, 대기 스레드 평균 35 |

앱은 거의 놀고 있고 MySQL CPU만 한도에 붙어 있습니다. 문제는 DB 쪽입니다.

![v1 컨테이너 CPU](images/panel-01-product-list-v1-baseline-container-cpu.png)

### 3.2 원인 분석

**① 인덱스가 없어 100만 행을 매번 훑고 정렬한다**

```sql
SELECT ... FROM product WHERE category_id = ? AND status = 'ON_SALE'
ORDER BY created_at DESC LIMIT 20 OFFSET ?
```

`EXPLAIN ANALYZE` 결과 테이블 풀 스캔(100만 행) → 조건에 맞는 1만 8천 행 → filesort → 20건 반환에 **818ms**. 페이지 계산용 `COUNT(*)` 쿼리도 같은 풀 스캔으로 **720ms** 가 걸립니다. MySQL이 초당 400만 행 이상을 읽고 있었습니다.

![EXPLAIN 비교](images/term-explain-product.png)

**② N+1: 요청 하나에 SQL 23개**

엔티티를 그대로 응답으로 바꾸면서 지연 로딩된 `category`, `seller` 에 접근합니다. 목록 1 + COUNT 1 + 카테고리 1 + **판매자 20** = 23개의 SQL이 나갑니다.

![N+1 SQL 로그](images/term-n-plus-1.png)

**③ OFFSET 페이징**

인덱스를 만들어도 `OFFSET 10000` 은 앞의 1만 건을 읽고 버립니다. 뒤 페이지로 갈수록 느려집니다.

### 3.3 해결

**1단계: 복합 인덱스** (`V2__add_query_indexes.sql`)

```sql
CREATE INDEX idx_product_category_status_created ON product (category_id, status, created_at);
```

등치 조건 2개(`category_id`, `status`) 다음에 정렬 컬럼(`created_at`)을 두어, 인덱스를 거꾸로 읽기만 하면 정렬된 결과가 나오게 했습니다(filesort 제거). InnoDB 보조 인덱스는 끝에 PK(`id`)를 갖고 있어 아래 커서 조건 `(created_at, id)` 도 같은 인덱스로 처리됩니다.

| 쿼리 | 인덱스 전 | 인덱스 후 |
|---|---:|---:|
| 목록 첫 페이지 | 818ms (풀 스캔 + filesort) | **0.33ms** (인덱스 역순 탐색, 20행만 읽음) |
| COUNT | 720ms | 5.3ms (커버링 인덱스) |
| OFFSET 10000 | | 336ms (1만 20행을 읽고 버림) |

**2단계: DTO 프로젝션 + JOIN 으로 N+1 제거**

```java
@Query("""
    select new com.dealrush.product.dto.ProductResponse(p.id, p.name, p.price, c.name, s.name, p.createdAt)
    from Product p join p.category c join p.seller s
    where p.category.id = :categoryId and p.status = :status
      and (p.createdAt < :createdAt or (p.createdAt = :createdAt and p.id < :id))
    order by p.createdAt desc, p.id desc
    """)
List<ProductResponse> findNextPage(..., Limit limit);
```

- 필요한 컬럼만 읽고(`description` 같은 큰 컬럼 제외) 카테고리·판매자는 JOIN으로 한 번에 가져옵니다. **SQL 23개 → 1개.**
- 엔티티 `fetch join` 으로도 N+1은 풀리지만 DTO로 바로 조회했습니다. 목록 화면은 수정할 일이 없어 엔티티를 영속성 컨텍스트에 올릴 필요가 없고, 필요한 컬럼만 읽을 수 있기 때문입니다.

**3단계: 커서 페이징, COUNT 제거**

- 마지막으로 본 `(createdAt, id)` 를 Base64 커서로 돌려주고, 다음 요청은 그 뒤부터 인덱스를 바로 탐색합니다. `created_at` 이 같은 상품이 있어도 `id` 로 순서가 정해져 누락·중복이 없습니다.
- 전체 건수 대신 `size + 1` 건을 읽어 다음 페이지가 있는지(`hasNext`)만 판단합니다.
- v1과 v2가 **같은 순서의 같은 상품** 을 돌려주는지 확인했고, 커서 인코딩은 단위 테스트(`ProductCursorTest`)로 검증합니다.

### 3.4 결과

| 단계 | TPS | p95 | 에러율 | 요청당 SQL |
|---|---:|---:|---:|---:|
| v1 | 2.15 | 29.4초 | 4.95% | 23 |
| v1 + 인덱스 | 360.7 | 223.9ms | 0% | 23 |
| **v2** (DTO + JOIN + 커서) | **1,826** | **70.9ms** | 0% | **1** |

페이지 깊이별 단일 요청 응답시간 (`product-page-depth-benchmark.csv`):

| 페이지 (OFFSET) | v1 | v2 |
|---|---:|---:|
| 0 (0) | 21.9ms | 5.0ms |
| 500 (10,000) | 40.0ms | 5.6ms |
| 850 (17,000) | **674.7ms** | **7.5ms** |

v2에서는 MySQL CPU가 0.94 vCPU로 내려가고 **앱 CPU가 1.47 / 1.5 vCPU** 로 올라갔습니다. 병목이 DB에서 앱으로 옮겨간 것이고, 이 이상은 앱 서버를 늘려야 합니다(9장).

![v2 컨테이너 CPU](images/panel-07-product-list-v2-container-cpu.png)

### 3.5 트레이드오프

- 커서 페이징은 **특정 페이지 번호로 바로 이동할 수 없습니다.** 무한 스크롤·"더 보기" UI를 전제로 했고, 페이지 번호가 꼭 필요한 관리자 화면 같은 곳은 v1 방식이 맞습니다.
- 전체 건수를 보여주지 않습니다. 필요하면 카테고리별 건수를 따로 캐시하는 편이 매 요청 COUNT보다 낫습니다.
- 인덱스는 쓰기 비용을 늘립니다. 상품 등록·수정은 조회보다 훨씬 적어 감수할 만하다고 판단했습니다.

---

## 4. 병목 2: 인기 상품

![인기 상품 결과](images/chart-popular.png)

### 4.1 증상

최근 7일 결제 완료 주문을 상품별로 합산해 TOP 10을 보여주는 API입니다. 50 VU에서 **1.8 TPS, p95 30.0초**, MySQL CPU 1.5 vCPU(한도), 초당 약 390만 행을 읽었습니다.

### 4.2 원인 분석

```
-> Table scan on o  (rows=2e+6)                              -- 주문 200만 행 풀 스캔
   -> Filter: status = 'PAID' and created_at >= now() - 7일  (rows=221,637)
      -> Aggregate using temporary table                     (rows=181,115)
         -> Sort ... limit 10                                (actual time=873ms)
```

요청마다 200만 행을 읽어 18만 개 그룹으로 집계합니다. 결과는 모든 사용자에게 같고, 몇 분 늦게 반영돼도 문제없는 데이터인데 매번 새로 계산하고 있었습니다.

### 4.3 해결

**1단계: 커버링 인덱스**

```sql
CREATE INDEX idx_orders_status_created_product ON orders (status, created_at, product_id, quantity);
```

집계에 필요한 컬럼을 모두 인덱스에 넣어 테이블을 읽지 않게 했습니다. 범위 탐색은 74ms로 줄었지만 18만 그룹을 임시 테이블로 합산하는 비용이 남아 **873ms → 399ms** 에 그쳤고, 부하 테스트에서도 2.6 TPS였습니다. **인덱스로 해결할 수 있는 문제가 아니라고 판단했습니다.**

**2단계: Redis 캐시 (cache-aside + refresh-ahead)**

- 결과를 Redis에 JSON으로 저장합니다(TTL 10분).
- 스케줄러가 **1분마다 미리 다시 계산** 해 덮어씁니다. TTL이 끝나기 전에 갱신되므로 평소에는 캐시가 비지 않습니다.

**3단계: 캐시 스탬피드 방지**

캐시가 비어 있는 순간(최초 기동, Redis 재시작)에 몰린 요청이 모두 DB로 가면 v1과 같은 상황이 됩니다. Redis `SET NX`(락)를 잡은 요청 하나만 DB에서 집계하고, 나머지는 50ms 간격으로 캐시를 다시 확인합니다.

```java
if (tryLock(token)) {                       // SET lock:popular-products <token> NX EX 5
    try {
        List<PopularProduct> cached = readCache();   // 기다리는 사이 채워졌을 수 있다
        return cached != null ? cached : loadAndCache();
    } finally {
        unlock(token);                       // Lua: 내 토큰일 때만 DEL
    }
}
```

- 락 해제는 Lua 스크립트로 "내가 건 락일 때만" 지웁니다. 락이 만료된 뒤 다른 요청이 잡은 락을 지우는 사고를 막기 위해서입니다.
- 락을 가진 요청이 2초 넘게 끝나지 않으면 기다리던 요청은 직접 DB를 조회합니다(무한 대기 방지).

### 4.4 결과

| 단계 | TPS | p95 | MySQL CPU |
|---|---:|---:|---:|
| v1 | 1.8 | 30.0초 | 1.5 vCPU (한도) |
| v1 + 커버링 인덱스 | 2.6 | 20.9초 | 1.5 vCPU |
| **v2** (캐시) | **7,025** | **12.3ms** | 0.02 vCPU |

**스탬피드 방지 확인**: 캐시를 지운 직후 200개 요청을 동시에 보내는 시험을 3번 반복했고, 3번 모두 **DB 집계는 1회** 였습니다(`app_popular_db_load_total` 카운터). 200개 요청은 모두 정상 응답했고, 중앙값은 586~666ms였습니다.

![스탬피드 확인](images/term-stampede.png)

### 4.5 트레이드오프

- 인기 순위가 **최대 1분 늦게** 반영됩니다. 기획상 허용 범위라고 가정했습니다.
- Redis가 죽으면 모든 요청이 락 획득에 실패하고 DB로 갑니다. 운영에서는 로컬 캐시(Caffeine)를 앞에 한 겹 더 두거나, 마지막으로 성공한 결과를 메모리에 들고 있는 방식이 필요합니다.

---

## 5. 병목 3: 선착순 쿠폰

![쿠폰 결과](images/chart-coupon.png)

### 5.1 증상

1,000장 한정 쿠폰에 5,000명이 두 번씩 동시에 클릭(요청 10,000건)했습니다.

| 지표 | 값 |
|---|---:|
| 실제 발급 행 수 | **6,088장** (한도 1,000) |
| 같은 사용자 중복 발급 | 1,088건 |
| `issued_quantity` 컬럼 값 | **900** (실제 6,088장인데) |

![v1 정합성 확인](images/term-coupon-v1.png)

### 5.2 원인 분석

```java
@Transactional
public IssueResult issue(Long eventId, Long userId) {
    CouponEvent event = eventRepository.findById(eventId).orElseThrow();
    if (issueRepository.existsByEventIdAndUserId(eventId, userId)) return DUPLICATE;  // ①
    if (event.isSoldOut()) return SOLD_OUT;                                          // ②
    event.increaseIssuedQuantity();                                                  // ③
    issueRepository.save(new CouponIssue(eventId, userId));
    return SUCCESS;
}
```

"읽고 → 검사하고 → 쓰기"가 원자적이지 않습니다.

- 동시에 들어온 요청이 같은 `issued_quantity` 를 읽고 ②를 함께 통과 → **초과 발급**.
- ③은 변경 감지로 "내가 읽은 값 + 1"을 덮어씁니다. 100개 요청이 999를 읽으면 100장이 나가도 값은 1,000 → **갱신 손실**. 그래서 6,088장이 나갔는데 컬럼은 900입니다.
- 같은 사용자의 두 요청이 ①을 동시에 통과 → **중복 발급**.

### 5.3 해결

**시도 1: UNIQUE 제약 (`V3`)**

`(event_id, user_id)` 에 UNIQUE 제약을 걸었습니다. 중복은 0이 됐지만 **4,932장이 발급** 됐고, 제약 위반 예외가 10.4% 에러로 나갔습니다. 제약은 "1인 1매"의 최종 방어선일 뿐, 수량 초과는 막지 못합니다. 제약은 남겨 두고 다음 단계로 갔습니다.

**시도 2: 비관적 락 (v2)**

```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
@Query("select e from CouponEvent e where e.id = :id")
Optional<CouponEvent> findByIdForUpdate(Long id);   // SELECT ... FOR UPDATE
```

이벤트 행에 배타 락을 걸어 요청을 한 줄로 세웠습니다. 정확히 1,000장이 발급됩니다. 하지만 **모든 요청이 행 하나의 락을 차례로 기다리고**, 기다리는 동안 DB 커넥션을 붙잡습니다. 매진된 뒤에도 "매진인지 확인"하려고 락을 잡아야 합니다.

**시도 3: Redis Lua 스크립트 (v3)**

```lua
if redis.call('SISMEMBER', KEYS[1], ARGV[1]) == 1 then return 1 end   -- 이미 받음
if redis.call('SCARD', KEYS[1]) >= tonumber(ARGV[2]) then return 2 end -- 매진
redis.call('SADD', KEYS[1], ARGV[1])
return 0                                                                -- 발급
```

- Redis는 명령을 하나씩 실행하고, Lua 스크립트 실행 중에는 다른 명령이 끼어들지 않습니다. **락 없이** 중복·수량 확인과 발급이 한 번에 끝납니다.
- 매진·중복 요청은 Redis에서 끝나고 DB에 닿지 않습니다. DB에는 **당첨된 1,000건만** 기록합니다.
- DB 기록이 실패하면 Redis에서도 되돌려(`SREM`) 두 저장소가 어긋나지 않게 했습니다.

### 5.4 결과

| 방식 | 발급 수 | 중복 | 에러율 | TPS | p95 |
|---|---:|---:|---:|---:|---:|
| v1 | 6,088 | 1,088 | 0% | 471 | 1.37초 |
| v1 + UNIQUE | 4,932 | 0 | 10.4% | 369 | 2.09초 |
| v2 비관적 락 | **1,000** | 0 | 0% | 722 | 1.10초 |
| **v3 Redis Lua** | **1,000** | 0 | 0% | **1,996** | **516ms** |
| v2 비관적 락 (2만 명) | 1,000 | 0 | 0% | 1,416 | 448ms |
| **v3 Redis Lua (2만 명)** | 1,000 | 0 | 0% | **5,783** | **96.7ms** |

정합성은 k6 결과가 아니라 **DB를 직접 조회** 해 확인했습니다(`/api/admin/coupon-events/{id}/stats`: 발급 행 수, 사용자 수, 중복 수, 컬럼 값).

![v3 정합성 확인](images/term-coupon-v3.png)

5,000명 테스트는 5~30초로 짧아 JIT 워밍업 영향이 섞여 있습니다. 2만 명(요청 4만 건)으로 다시 재면 v3가 v2보다 **TPS 4.1배, p95 1/4.6** 입니다.

### 5.5 트레이드오프

- **Redis와 DB 두 곳에 기록** 합니다. `SADD` 후 DB 저장 전에 앱이 죽으면 Redis에는 발급, DB에는 없는 상태가 남습니다. 운영이라면 주기적인 대사(reconciliation) 배치나, 발급 이벤트를 메시지 큐에 넣고 소비자가 DB에 쓰는 방식이 필요합니다.
- Redis 데이터가 사라지면(재시작, 장애) 발급 현황이 사라집니다. AOF 영속화 또는 DB 기준으로 Redis를 다시 채우는 절차가 필요합니다.
- 비관적 락은 느리지만 단순하고 DB 하나로 끝납니다. 동시 요청이 수백 건 수준이라면 v2로도 충분하고, 그보다 많을 때 v3의 복잡도를 감수할 가치가 있습니다.

---

## 6. 병목 4: 주문과 외부 결제

![주문 결과](images/chart-order.png)

### 6.1 증상

주문 30건/s와 상품 조회 100건/s를 함께 흘렸습니다. 결제(PG)는 300~700ms 걸립니다.

| 지표 | v1 |
|---|---:|
| 상품 조회 p95 | **31.5초** (주문과 상관없는 API) |
| 주문 p95 | 32.5초 |
| 유실된 요청 (k6가 보내지 못함) | **3,856건** |
| HikariCP | 사용 중 10/10, **대기 스레드 최대 191** |
| Tomcat 스레드 | **200/200** 사용 중 |

![v1 HikariCP](images/panel-04-order-v1-baseline-hikari.png)

k6가 본 응답시간은 테스트 내내 **일정하게 늘어납니다.** 처리량보다 유입량이 많아 대기열이 계속 쌓이고 있다는 뜻입니다.

![v1 k6 응답시간](images/panel-04-order-v1-baseline-k6-latency.png)

### 6.2 원인 분석

```java
@Transactional
public OrderResponse placeOrder(OrderRequest request) {
    productRepository.decreaseStock(...);              // DB
    Order order = orderRepository.save(Order.pending(...));
    PaymentConfirmResponse payment = paymentClient.confirm(...);   // 외부 PG, 300~700ms
    order.markPaid(payment.paymentKey());
    return OrderResponse.from(order);
}
```

트랜잭션 안에서 PG를 호출하니 **PG 응답을 기다리는 동안 DB 커넥션을 쥐고 있습니다.** 커넥션 10개를 평균 0.5초씩 잡으면 이론상 초당 20건이 한계인데 30건이 들어옵니다.

1. 남는 주문이 커넥션을 기다리며 Tomcat 스레드를 붙잡고,
2. 상품 조회도 같은 커넥션 풀을 써야 하므로 그 뒤에 줄을 서고,
3. 스레드 200개가 모두 묶이면 새 요청은 작업 스레드조차 받지 못하고 대기합니다.

**외부 시스템 하나가 느린 것이 커넥션 풀을 통해 서비스 전체로 번진 것** 입니다.

### 6.3 해결

**1단계: 트랜잭션 분리**

```
TX1: 재고 차감 + 주문(PENDING) 생성   ← 수 ms, 커밋하고 커넥션 반납
     PG 승인 호출                      ← 트랜잭션 없음
TX2: 결제 완료(PAID) 처리             ← 수 ms
```

그런데 **이렇게 고쳐도 결과가 거의 같았습니다** (조회 p95 30.6초, 유실 3,684건). HikariCP 대기 스레드도 여전히 191이었습니다.

**2단계: OSIV 끄기**

원인은 Spring Boot에서 기본으로 켜져 있는 **OSIV(Open Session In View)** 였습니다.

- OSIV는 화면 렌더링 중 지연 로딩을 위해 요청이 시작될 때 영속성 컨텍스트를 열고 **요청이 끝날 때 닫습니다.**
- Spring의 `HibernateJpaVendorAdapter` 는 커넥션 처리 방식을 `DELAYED_ACQUISITION_AND_HOLD` 로 설정합니다. 처음 필요할 때 커넥션을 얻고, **영속성 컨텍스트가 닫힐 때까지 들고 있습니다.**
- 그래서 TX1이 커밋돼도 커넥션은 반납되지 않고, PG 호출을 기다리는 동안 그대로 붙잡혀 있었습니다.

`spring.jpa.open-in-view=false` 로 끄자 비로소 커넥션이 트랜잭션이 끝날 때마다 반납됐습니다.

| | OSIV 켜짐 | OSIV 꺼짐 |
|---|---|---|
| 커넥션 점유 구간 | 요청 전체 (PG 대기 포함) | TX1, TX2 동안만 |
| HikariCP 사용 중 (최대) | 10/10 | 1 |
| 대기 스레드 (최대) | 191 | 0 |

![OSIV 켜짐/꺼짐 k6 결과](images/term-order-osiv.png)

**3단계: 타임아웃과 보상 처리**

- v1의 HTTP 클라이언트에는 타임아웃이 없어 PG가 느려지면 그만큼 기다립니다. v2는 **연결 1초, 응답 2초** (평소 응답 300~700ms의 약 3배)로 제한했습니다.
- PG 호출이 실패하면 주문을 `CANCELED` 로 바꾸고 재고를 되돌리는 **보상 트랜잭션** 을 실행한 뒤 503을 돌려줍니다.

### 6.4 결과

| 단계 | 조회 p95 | 주문 p95 | 유실 | 에러율 |
|---|---:|---:|---:|---:|
| v1 | 31.5초 | 32.5초 | 3,856 | 0% |
| v2 트랜잭션 분리 (OSIV 켜짐) | 30.6초 | 31.4초 | 3,684 | 0% |
| **v2 + OSIV 끔** | **4.2ms** | **693.5ms** | **0** | **0%** |

주문 p95 693.5ms는 거의 전부 PG 응답 시간(300~700ms)입니다. 이제 주문 처리량은 커넥션 수가 아니라 PG 속도에 따라 정해집니다.

![v2 HikariCP](images/panel-15-order-v2-osiv-off-hikari.png)

**PG 장애 상황 확인**: Mock PG의 응답을 1~4초로 늦추고 같은 부하를 다시 걸었습니다.

| 지표 | 결과 |
|---|---|
| 상품 조회 p95 | **2.36ms**, 에러 0% (영향 없음) |
| 주문 p95 | 2.01초 (응답 타임아웃 2초에서 끊김) |
| 주문 실패 | 66.75% (2,404 / 3,601건, 2초를 넘긴 PG 응답) |
| 보상 처리 | 실패 2,404건 **모두 `CANCELED` 처리, 재고 복구** |

느린 외부 시스템이 더 이상 다른 API로 번지지 않고, 실패한 주문도 데이터가 어긋나지 않습니다.

### 6.5 트레이드오프

- 트랜잭션을 나누면 **중간 상태(PENDING)** 가 생깁니다. 결제 중에 앱이 죽으면 PENDING 주문이 남으므로, 일정 시간이 지난 PENDING을 정리하는 배치가 필요합니다.
- **타임아웃은 "실패"가 아니라 "모름"** 입니다. 우리 쪽에서 2초에 끊어도 PG는 승인했을 수 있습니다. 실제 서비스라면 PG 거래 조회 API로 확인하거나 망취소를 요청해야 하고, 재시도를 위해 멱등 키(주문 ID)를 PG에 넘겨야 합니다.
- OSIV를 끄면 컨트롤러·뷰에서 지연 로딩을 쓸 수 없습니다. 이 프로젝트는 서비스 계층에서 DTO로 바꿔 반환하므로 영향이 없었습니다.

---

## 7. 측정하면서 부딪힌 문제

### 7.1 부하가 걸리면 모니터링이 먼저 죽는다

주문 v1 테스트를 처음 돌렸을 때 Grafana 그래프가 군데군데 비어 있었습니다. Prometheus 수집이 **81% 실패** 하고 있었습니다.

- 원인: Actuator(`/actuator/prometheus`)가 서비스 API와 **같은 Tomcat 스레드 풀** 을 썼습니다. 스레드 200개가 모두 묶이자 수집 요청도 처리되지 못했습니다. 가장 지표가 필요한 순간에 지표가 사라지는 구조였습니다.
- 해결: `management.server.port=8081` 로 관리 포트를 분리해 별도 스레드 풀로 응답하게 했고, 해당 테스트 2개(v1, v2 OSIV 켜짐)를 다시 측정했습니다. 다시 잰 결과도 처음과 비슷했습니다(조회 p95 30.8초 → 31.5초, 31.1초 → 30.6초). 첫 측정 결과도 `*-run1` 파일로 남겨 두었습니다.

### 7.2 서버 지표와 사용자 체감이 다르다

주문 v1에서 서버의 `http.server.requests` p95는 3~4초였는데, k6가 잰 p95는 **31.5초** 였습니다.

![서버 지표 p95](images/panel-04-order-v1-baseline-api-p95.png)

서버 타이머는 요청이 Tomcat 작업 스레드에 배정되고 필터가 실행될 때부터 잽니다. 스레드 200개가 모두 바쁠 때 연결이 작업 스레드를 기다리는 시간은 잡히지 않습니다. 서버 지표만 봤다면 "3~4초니까 조금 느리다" 정도로 판단했을 것입니다. 그래서 개선 여부는 k6 지표로 판단하고, 서버 지표(HikariCP, Tomcat, SQL 수)는 원인을 찾는 데 썼습니다.

### 7.3 cAdvisor가 동작하지 않았다

컨테이너별 CPU를 보려고 cAdvisor를 붙였지만, 이 환경의 Docker가 쓰는 containerd 스냅샷터와 호환되지 않아 컨테이너 정보를 읽지 못했습니다. cgroup 파일(`cpuacct.usage`, `memory.usage_in_bytes`)을 직접 읽고 Docker 소켓에서 컨테이너 이름만 가져오는 exporter를 Python 76줄로 만들어 대신했습니다(`infra/container-exporter/exporter.py`). 앱·DB 중 어디가 병목인지 판단하는 데 가장 많이 쓴 지표가 이것입니다.

### 7.4 끝난 테스트의 값이 다음 테스트 그래프에 섞였다

k6 결과는 remote write로 Prometheus에 들어가는데, 테스트가 끝나도 마지막 값이 Prometheus 기본 조회 범위(5분) 동안 계속 보입니다. 테스트를 연달아 돌리니 OSIV를 끈 테스트(p95 약 0.7초) 그래프에 직전 테스트의 30초짜리 선이 겹쳐 보였습니다. 패널 쿼리에 **최근 15초 안에 갱신된 시계열만** 남기는 조건(`m and (time() - timestamp(m) < 15)`)을 넣어 해결하고 캡처를 다시 했습니다. 처음에는 `on(instance)` 로 묶어 비교했는데, k6 시계열에는 `instance` 라벨이 없어 필터가 동작하지 않았고, 시계열별로 비교하도록 고쳤습니다.

### 7.5 그 밖에

- **시드 데이터 한글 깨짐**: MySQL 클라이언트 기본 문자셋으로 시드를 넣어 상품명이 깨졌습니다. `--default-character-set=utf8mb4` 로 다시 넣었습니다.
- **환경 변수로 준 로그 설정이 적용되지 않음**: `LOGGING_LEVEL_ORG_HIBERNATE_SQL` 은 Spring의 relaxed binding을 거치며 `org.hibernate.sql` (소문자)이 되는데, 로거 이름은 대소문자를 구분해 `org.hibernate.SQL` 에 적용되지 않았습니다. SQL 로그는 `SPRING_JPA_SHOW_SQL` 로 켰습니다.
- **테스트 간 간섭**: 주문 v1처럼 대기열이 쌓이는 테스트는 k6가 끝난 뒤에도 서버에 요청이 남습니다. `run.sh` 가 활성 커넥션이 0이 될 때까지 기다린 뒤 다음 테스트를 시작하게 했습니다.

---

## 8. 전체 결과

| 테스트 | 요청 수 | TPS | p95 | 에러율 | 비고 |
|---|---:|---:|---:|---:|---|
| 상품 목록 v1 | 323 | 2.15 | 29.4초 | 4.95% | SQL 23개/요청 |
| 상품 목록 v1 + 인덱스 | 43,285 | 360.7 | 223.9ms | 0% | |
| **상품 목록 v2** | 219,135 | **1,826** | **70.9ms** | 0% | SQL 1개/요청 |
| 인기 상품 v1 | 256 | 1.8 | 30.0초 | 1.56% | |
| 인기 상품 v1 + 인덱스 | 348 | 2.6 | 20.9초 | 2.01% | |
| **인기 상품 v2** | 843,033 | **7,025** | **12.3ms** | 0% | |
| 쿠폰 v1 | 10,001 | 471 | 1.37초 | 0% | 6,088장 발급, 중복 1,088 |
| 쿠폰 v1 + UNIQUE | 10,001 | 369 | 2.09초 | 10.4% | 4,932장 발급 |
| 쿠폰 v2 비관적 락 | 10,001 | 722 | 1.10초 | 0% | 1,000장 |
| **쿠폰 v3 Redis Lua** | 10,001 | **1,996** | **516ms** | 0% | 1,000장 |
| 쿠폰 v2 (2만 명) | 40,001 | 1,416 | 448ms | 0% | 1,000장 |
| **쿠폰 v3 (2만 명)** | 40,001 | **5,783** | **96.7ms** | 0% | 1,000장 |
| 주문 v1 | 11,475 | 76.5 | 조회 31.5초 / 주문 32.5초 | 0% | 유실 3,856 |
| 주문 v2 (OSIV 켜짐) | 11,690 | 77.9 | 조회 30.6초 / 주문 31.4초 | 0% | 유실 3,684 |
| **주문 v2 (OSIV 꺼짐)** | 15,602 | **129.4** | **조회 4.2ms / 주문 693.5ms** | 0% | 유실 0 |
| 주문 v2, PG 1~4초 | 15,602 | 127.9 | 조회 2.36ms / 주문 2.01초 | 주문 66.75% | 실패 전부 보상 처리 |

- 쿠폰 요청 수의 1건은 테스트 시작 전 이벤트 초기화 요청입니다.
- 원본: [load-test/results/summary.md](../load-test/results/summary.md), 각 `<label>.txt` / `<label>.json`

---

## 9. 한계와 다음 단계

### 한계

- **한 대의 호스트에서 측정** 했습니다. k6도 같은 호스트에서 돌아 처리량이 높은 테스트에서는 k6가 0.6~1.2 vCPU를 썼습니다. 절대 수치보다 **같은 조건에서의 개선 전후 비교** 로 봐야 합니다.
- 테스트는 2분 내외로 짧습니다. 메모리 누수, GC, 커넥션 재사용 같은 장시간 문제는 보지 않았습니다.
- Mock PG는 지연만 흉내 냅니다. 실제 PG의 멱등성, 거래 조회, 망취소는 구현하지 않았습니다.
- Redis는 단일 인스턴스이고 장애·영속화는 다루지 않았습니다.

### 다음 단계

| 대상 | 현재 병목 | 다음에 해볼 것 |
|---|---|---|
| 상품 목록 v2 | 앱 CPU 1.47 / 1.5 vCPU | 앱 인스턴스 수평 확장, JSON 직렬화 비용 프로파일링 |
| 인기 상품 v2 | 앱 CPU (Redis 왕복 + JSON 역직렬화) | 로컬 캐시(Caffeine)를 앞에 두는 2단 캐시 |
| 쿠폰 v3 | Redis·DB 이중 기록 | 발급 이벤트를 큐로 비동기 저장, 대사 배치 |
| 주문 v2 | PG 응답 속도 | 서킷 브레이커(Resilience4j)로 PG 장애 시 빠른 실패, PENDING 정리 배치, 멱등 키 |

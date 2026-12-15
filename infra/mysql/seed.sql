-- 부하 테스트용 데이터 (앱이 Flyway 로 스키마를 만든 뒤 실행)
--   category 50 / seller 5,000 / product 1,000,000 / orders 2,000,000 / coupon_event 1
-- 실행: docker exec -i dealrush-mysql mysql --default-character-set=utf8mb4 -uroot -proot dealrush < infra/mysql/seed.sql
SET SESSION cte_max_recursion_depth = 2000000;

INSERT INTO category (name)
WITH RECURSIVE seq(n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM seq WHERE n < 50)
SELECT CONCAT(ELT(1 + MOD(n - 1, 10), '과일', '채소', '정육', '수산', '간편식', '생활용품', '가전', '패션', '뷰티', '도서'),
              ' ', CEIL(n / 10))
FROM seq;

INSERT INTO seller (name, grade)
WITH RECURSIVE seq(n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM seq WHERE n < 5000)
SELECT CONCAT('판매자-', LPAD(n, 4, '0')), ELT(1 + MOD(n, 3), 'GOLD', 'SILVER', 'BRONZE')
FROM seq;

-- 카테고리마다 2만 개, 그중 90%가 판매 중(ON_SALE). id 가 클수록 최근 등록 상품.
INSERT INTO product (category_id, seller_id, name, price, stock, status, description, created_at, updated_at)
WITH RECURSIVE seq(n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM seq WHERE n < 1000000)
SELECT 1 + MOD(n * 7, 50),
       1 + MOD(n * 31, 5000),
       CONCAT('타임딜 상품 ', n),
       1000 * (1 + MOD(n * 13, 300)),
       100000,
       IF(MOD(FLOOR(n / 50), 10) = 0, 'SOLD_OUT', 'ON_SALE'),
       REPEAT('신선하고 저렴한 타임딜 특가 상품입니다. ', 8),
       TIMESTAMP('2026-01-01 00:00:00') + INTERVAL (n * 25) SECOND,
       TIMESTAMP('2026-01-01 00:00:00') + INTERVAL (n * 25) SECOND
FROM seq;

-- 최근 60일 주문 200만 건. 상품 id 가 작을수록 주문이 몰리도록 치우치게 생성(인기 상품).
INSERT INTO orders (user_id, product_id, quantity, amount, status, payment_key, created_at, updated_at)
WITH RECURSIVE seq(n) AS (SELECT 1 UNION ALL SELECT n + 1 FROM seq WHERE n < 2000000)
SELECT 1 + FLOOR(RAND() * 100000),
       1 + FLOOR(POW(RAND(), 2) * 999999),
       1 + MOD(n, 3),
       (1 + MOD(n, 3)) * 10000,
       IF(MOD(n, 20) = 0, 'CANCELED', 'PAID'),
       CONCAT('seed_', n),
       NOW(6) - INTERVAL MOD(n * 7919, 60 * 86400) SECOND,
       NOW(6) - INTERVAL MOD(n * 7919, 60 * 86400) SECOND
FROM seq;

INSERT INTO coupon_event (name, total_quantity, issued_quantity, starts_at, ends_at)
VALUES ('연말 타임딜 선착순 1,000명 10,000원 쿠폰', 1000, 0, NOW(6), NOW(6) + INTERVAL 30 DAY);

ANALYZE TABLE category, seller, product, orders, coupon_event, coupon_issue;

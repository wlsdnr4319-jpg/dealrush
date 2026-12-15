-- [문제 1] 상품 목록: WHERE category_id = ? AND status = ? ORDER BY created_at DESC
--   등치 조건 2개 + 정렬 컬럼 순서로 묶어 filesort 를 없앤다.
--   InnoDB 보조 인덱스는 끝에 PK(id)를 품고 있어 (created_at, id) 커서 조건도 이 인덱스로 처리된다.
CREATE INDEX idx_product_category_status_created
    ON product (category_id, status, created_at);

-- [문제 2] 인기 상품: WHERE status = 'PAID' AND created_at >= ? GROUP BY product_id
--   집계에 필요한 컬럼(product_id, quantity)까지 넣은 커버링 인덱스로 테이블 접근을 없앤다.
CREATE INDEX idx_orders_status_created_product
    ON orders (status, created_at, product_id, quantity);

package com.dealrush.product;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** 최근 N일 결제 완료 주문 기준 인기 상품 TOP 10 집계 쿼리 */
@Repository
public class PopularProductQueryRepository {

    private static final String SQL = """
            SELECT p.id, p.name, p.price, t.order_count, t.total_quantity
            FROM (
                SELECT o.product_id, COUNT(*) AS order_count, SUM(o.quantity) AS total_quantity
                FROM orders o
                WHERE o.status = 'PAID'
                  AND o.created_at >= ?
                GROUP BY o.product_id
                ORDER BY order_count DESC, o.product_id
                LIMIT ?
            ) t
            JOIN product p ON p.id = t.product_id
            ORDER BY t.order_count DESC, p.id
            """;

    private final JdbcTemplate jdbcTemplate;

    public PopularProductQueryRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<PopularProduct> findTop(LocalDateTime since, int limit) {
        return jdbcTemplate.query(SQL, (rs, rowNum) -> new PopularProduct(
                rs.getLong("id"),
                rs.getString("name"),
                rs.getInt("price"),
                rs.getLong("order_count"),
                rs.getLong("total_quantity")), Timestamp.valueOf(since), limit);
    }
}

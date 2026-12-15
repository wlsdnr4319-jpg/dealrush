package com.dealrush.common.querycount;

import org.hibernate.resource.jdbc.spi.StatementInspector;

/** Hibernate 가 SQL 을 준비할 때마다 호출된다. 쿼리를 바꾸지 않고 개수만 센다. */
public class QueryCountInspector implements StatementInspector {

    @Override
    public String inspect(String sql) {
        QueryCounter.increment();
        return sql;
    }
}

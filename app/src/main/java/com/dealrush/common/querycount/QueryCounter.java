package com.dealrush.common.querycount;

/**
 * 요청 하나에서 실행된 SQL 개수를 센다. (N+1 을 숫자로 확인하기 위한 용도)
 * Tomcat 요청 스레드 단위로 동작하므로 ThreadLocal 로 충분하다.
 */
public final class QueryCounter {

    private static final ThreadLocal<int[]> COUNT = ThreadLocal.withInitial(() -> new int[1]);

    private QueryCounter() {
    }

    public static void increment() {
        COUNT.get()[0]++;
    }

    public static int current() {
        return COUNT.get()[0];
    }

    public static void reset() {
        COUNT.get()[0] = 0;
    }

    public static void clear() {
        COUNT.remove();
    }
}

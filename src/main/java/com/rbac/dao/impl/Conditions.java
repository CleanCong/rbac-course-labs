package com.rbac.dao.impl;

/**
 * 关键字查询的共用处理：判空与 LIKE 通配符转义。
 *
 * 两族都要做同一件事，所以不放在各自的 DAO 里。转义符选的是感叹号而不是反斜杠，
 * 因为反斜杠在 MySQL 的字符串字面量里自身需要转义，SQLite 又要求显式写 ESCAPE，
 * 两边写法会不一样；换成感叹号之后，两族的 LIKE 子句可以逐字相同。
 */
public final class Conditions {

    /** 关键字里的转义符，与 SQL 里的 ESCAPE 子句保持一致。 */
    private static final String ESCAPE_CHAR = "!";

    /** 工具类，不需要实例。 */
    private Conditions() {
    }

    /** 关键字是否有实际内容。空白串按“没有过滤条件”处理，避免查出一堆无意义的结果。 */
    public static boolean hasText(String keyword) {
        return keyword != null && !keyword.trim().isEmpty();
    }

    /**
     * 把关键字转成“包含匹配”的 LIKE 模式。
     *
     * 用户输入的 % 和 _ 本身是 LIKE 的通配符，不转义的话搜 “a_b” 会把 aXb 也查出来；
     * 转义符自己也要先转，否则用户输入一个感叹号就会把后面的字符吃掉。
     */
    public static String likePattern(String keyword) {
        String escaped = keyword.trim()
                .replace(ESCAPE_CHAR, ESCAPE_CHAR + ESCAPE_CHAR)
                .replace("%", ESCAPE_CHAR + "%")
                .replace("_", ESCAPE_CHAR + "_");
        return "%" + escaped + "%";
    }

    /** LIKE 子句里用的转义符，写 SQL 时拼进去，保证与 likePattern 的处理一致。 */
    public static String escapeClause() {
        return "ESCAPE '" + ESCAPE_CHAR + "'";
    }
}

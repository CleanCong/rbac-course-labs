package com.rbac.dao.impl.sqlite;

import com.rbac.dao.impl.JdbcExecutor;
import com.rbac.dao.impl.Timestamps;

import javax.sql.DataSource;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;

/**
 * SQLite 族 DAO 的公共装配：接上本族翻译器，并提供时间列的文本还原。
 *
 * readTime 放在这里而不是放在工具类里，是因为“时间列怎么读”本身就是方言：
 * MySQL 可以直接按日期类型取，SQLite 必须把字符串解析成对象。
 */
abstract class SqliteDaoSupport {

    protected final JdbcExecutor executor;

    protected SqliteDaoSupport(DataSource dataSource) {
        this.executor = new JdbcExecutor(dataSource, new SqliteErrorTranslator());
    }

    /** SQLite 没有日期类型，时间以 TEXT 存储，读出来必须自己解析。 */
    protected static LocalDateTime readTime(ResultSet resultSet, String column) throws SQLException {
        return Timestamps.fromText(resultSet.getString(column));
    }
}

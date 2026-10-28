package com.rbac.dao.impl;

import com.rbac.exception.DataMappingException;
import com.rbac.exception.PersistenceException;
import com.rbac.exception.SchemaException;
import com.rbac.tx.TransactionContext;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * JDBC 机械动作的统一入口：借还连接、绑定参数、遍历结果、翻译异常。
 *
 * 这里刻意不含任何一族的方言：SQL 由族实现传入，错误翻译由族实现提供，
 * 它自己只负责“所有族都一样”的那些步骤。这样六个 DAO 实现里就只剩下 SQL 与行映射，
 * 方言差异不会散落各处，也便于一眼看出哪部分是共性的、哪部分是族特有的。
 */
public final class JdbcExecutor {

    private static final Logger LOG = Logger.getLogger(JdbcExecutor.class.getName());

    /** 该族的连接池，由工厂构造时注入，因此同族三个 DAO 拿到的是同一个池。 */
    private final DataSource dataSource;
    /** 该族的错误翻译器，只有它认识自己数据库的错误码与消息格式。 */
    private final SqlErrorTranslator translator;

    /** 执行器只认 DataSource 与翻译器，不认识具体是哪个数据库。 */
    public JdbcExecutor(DataSource dataSource, SqlErrorTranslator translator) {
        this.dataSource = dataSource;
        this.translator = translator;
    }

    /**
     * 取本次操作要用的连接。
     *
     * 事务内直接复用绑定的那一条，这是“跨 DAO 事务”能成立的全部秘密：
     * 业务层的两个 DAO 调用之间没有传过任何连接，靠的是同一个线程上绑着的那一条。
     * 没有绑定就从池里借，行为与不做事务时完全一样。
     */
    private Connection acquire() throws SQLException {
        Connection bound = TransactionContext.current();
        return bound != null ? bound : dataSource.getConnection();
    }

    /**
     * 用完释放。
     *
     * 只有“自己借的”才关闭；事务里那条连接由 TransactionTemplate 负责提交或回滚，
     * 在这里关掉等于把还没提交的事务直接断掉。判断方式是比较对象身份，
     * 因为池每次借出的是不同的代理对象，命中就一定是事务绑定的那一条。
     */
    private static void release(Connection connection) {
        if (connection == null || connection == TransactionContext.current()) {
            return;
        }
        try {
            connection.close();
        } catch (SQLException e) {
            LOG.log(Level.FINE, "归还连接失败", e);
        }
    }

    /** 查一行，无结果返回 null。调用方需要自己判断 null 的含义。 */
    public <T> T queryOne(String sql, RowMapper<T> mapper, Object... params) {
        List<T> rows = queryList(sql, mapper, params);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /**
     * 查多行。
     *
     * 连接与语句分开管理：语句每次都用完即关，连接则区分是不是自己借的。
     * 无结果时返回空列表而不是 null，避免调用方每处都判空。
     */
    public <T> List<T> queryList(String sql, RowMapper<T> mapper, Object... params) {
        Connection connection = null;
        try {
            connection = acquire();
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                bind(statement, params);
                try (ResultSet resultSet = statement.executeQuery()) {
                    List<T> rows = new ArrayList<>();
                    while (resultSet.next()) {
                        rows.add(mapper.map(resultSet));
                    }
                    return rows;
                }
            }
        } catch (SQLException e) {
            throw translator.translate(e, sql);
        } catch (IllegalArgumentException e) {
            // 典型来源：UserStatus.fromCode 读到未知状态值，说明库里的数据被改坏了，不是查询本身有问题
            throw new DataMappingException("结果集映射失败：" + e.getMessage(), e);
        } finally {
            release(connection);
        }
    }

    /** 增删改，返回受影响行数。行数为 0 表示没有匹配的记录，由上层决定算不算失败。 */
    public int update(String sql, Object... params) {
        Connection connection = null;
        try {
            connection = acquire();
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                bind(statement, params);
                return statement.executeUpdate();
            }
        } catch (SQLException e) {
            throw translator.translate(e, sql);
        } finally {
            release(connection);
        }
    }

    /**
     * 插入并返回生成的主键。主键由数据库生成，插入前实体上还是 null，插入后回填。
     *
     * 如果驱动没有返回主键，说明这条 SQL 或这个驱动的行为不符合预期，
     * 这里直接报错而不是返回 0，因为 0 会被上层误读成“插入失败”。
     */
    public long insert(String sql, Object... params) {
        Connection connection = null;
        try {
            connection = acquire();
            try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                bind(statement, params);
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    if (keys.next()) {
                        long id = keys.getLong(1);
                        LOG.fine("插入成功，生成主键 " + id);
                        return id;
                    }
                    throw new PersistenceException("插入成功但驱动未返回生成主键：" + sql);
                }
            }
        } catch (SQLException e) {
            throw translator.translate(e, sql);
        } finally {
            release(connection);
        }
    }

    /**
     * 绑定参数。
     *
     * 时间统一按文本绑定：MySQL 会隐式转成 DATETIME，SQLite 直接存 TEXT，
     * 这样两库读写出来的值完全一致，也避开了 MySQL 把 DATETIME 截断到秒、
     * SQLite 保留毫秒所导致的比对失败。
     */
    private void bind(PreparedStatement statement, Object... params) throws SQLException {
        for (int i = 0; i < params.length; i++) {
            Object value = params[i];
            if (value instanceof LocalDateTime) {
                statement.setString(i + 1, Timestamps.toText((LocalDateTime) value));
            } else {
                statement.setObject(i + 1, value);
            }
        }
    }

    /** 表不存在时给出可操作的提示：告诉使用方先跑初始化脚本，而不是让他去猜 SQL 哪里写错了。 */
    public static SchemaException missingTable(String sql, String family, Throwable cause) {
        LOG.log(Level.WARNING, "表不存在或结构不符，族 " + family + "，SQL：" + sql);
        return new SchemaException("表不存在或结构不符（" + family + "），请先执行该族的初始化脚本：" + sql, cause);
    }
}

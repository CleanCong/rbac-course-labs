package com.rbac.init;

import com.rbac.exception.SchemaException;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/**
 * SQLite 族的初始化实现，绑定 db/schema-sqlite.sql。
 *
 * 脚本首句是 PRAGMA foreign_keys，它是会话级开关，放进事务会被静默忽略，
 * 因此这里统一按自动提交执行，保证脚本单独用命令行跑时行为一致。
 */
public final class SqliteDbInitializer implements DbInitializer {

    private static final String SCRIPT = "db/schema-sqlite.sql";

    /** 与 MySQL 族同一套流程，差别只在脚本文件与错误消息里的族名。 */
    @Override
    public void initialize(DataSource dataSource) {
        List<String> statements = SqlScript.split(SqlScript.read(SCRIPT));
        try (Connection connection = dataSource.getConnection()) {
            // SQLite 的 DDL 本可回滚，但脚本首句是 PRAGMA foreign_keys —— 它是会话级开关，
            // 在事务里执行会被静默忽略。为让脚本单独用 CLI 执行时同样有效，这里统一按自动提交执行。
            boolean autoCommit = connection.getAutoCommit();
            connection.setAutoCommit(true);
            try (Statement statement = connection.createStatement()) {
                for (String sql : statements) {
                    statement.execute(sql);
                }
            } finally {
                connection.setAutoCommit(autoCommit);
            }
        } catch (SQLException e) {
            throw new SchemaException("执行 SQLite 初始化脚本失败：" + e.getMessage(), e);
        }
    }
}

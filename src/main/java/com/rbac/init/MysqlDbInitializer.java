package com.rbac.init;

import com.rbac.exception.SchemaException;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;

/**
 * MySQL 族的初始化实现，绑定 db/schema-mysql.sql。
 *
 * 脚本路径写在这里，不通过参数传入：这样装配层不必知道哪个族对应哪个文件，
 * 族的细节被关在族实现内部。
 *
 * MySQL 的 DDL 会隐式提交，所以这里不做事务包裹，失败后重跑脚本即可回到干净状态。
 */
public final class MysqlDbInitializer implements DbInitializer {

    private static final String SCRIPT = "db/schema-mysql.sql";

    /** 读脚本、切语句、逐条执行；失败统一包装成 SchemaException，让调用方知道问题出在库结构而不是业务逻辑。 */
    @Override
    public void initialize(DataSource dataSource) {
        List<String> statements = SqlScript.split(SqlScript.read(SCRIPT));
        try (Connection connection = dataSource.getConnection()) {
            // MySQL 的 DDL 会隐式提交，包进事务也回滚不了，因此直接按自动提交逐条执行。
            // 中途失败时前面已建的表会留下，但脚本以 DROP TABLE IF EXISTS 开头，重跑即可回到干净状态。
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
            throw new SchemaException("执行 MySQL 初始化脚本失败：" + e.getMessage(), e);
        }
    }
}

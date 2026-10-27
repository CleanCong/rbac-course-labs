package com.rbac.dao.impl.mysql;

import com.rbac.dao.impl.JdbcExecutor;

import javax.sql.DataSource;

/**
 * MySQL 族 DAO 的公共装配：把同一族的翻译器接到执行器上。
 *
 * 三个 DAO 都从这里继承，因此它们用的是同一个执行器、同一个错误翻译规则，
 * 差别只在各自的 SQL 与行映射。新增一族时照这个形式再写一个即可。
 */
abstract class MysqlDaoSupport {

    protected final JdbcExecutor executor;

    protected MysqlDaoSupport(DataSource dataSource) {
        this.executor = new JdbcExecutor(dataSource, new MysqlErrorTranslator());
    }
}

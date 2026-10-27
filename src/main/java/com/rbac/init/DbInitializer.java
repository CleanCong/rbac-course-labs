package com.rbac.init;

import javax.sql.DataSource;

/**
 * 数据库初始化：在给定数据源上执行本族的建表与种子数据脚本。
 * 与抽象工厂同构，一族一个实现；脚本路径属于族内知识，不由调用方传入。
 */
public interface DbInitializer {

    /** 可重复执行（脚本以 DROP TABLE IF EXISTS 开头），失败抛 SchemaException。 */
    void initialize(DataSource dataSource);
}

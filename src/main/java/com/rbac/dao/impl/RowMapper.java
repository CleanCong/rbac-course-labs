package com.rbac.dao.impl;

import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * 结果集当前行到实体对象的映射。
 *
 * 做成接口而不写成工具方法，是因为两族的“读时间”方式不同：
 * MySQL 的列是真日期类型，可以直接取 LocalDateTime；
 * SQLite 的时间列是 TEXT，必须自己解析字符串。这个差异只能由族实现吸收。
 */
public interface RowMapper<T> {

    /** 把结果集当前行映射成一个实体，调用方保证已经调用过 next()。 */
    T map(ResultSet resultSet) throws SQLException;
}

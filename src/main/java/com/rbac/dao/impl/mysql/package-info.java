package com.rbac.dao.impl.mysql;

/**
 * MySQL 族的 DAO 实现与错误翻译。
 *
 * 本包是唯一认识 MySQL 错误码的地方：1062 是唯一冲突，1452 是外键违反，3819 是 CHECK 违反，
 * 1048 是非空违反。这些数字不会出现在包外的任何一行代码里，上层看到的是统一的异常类型。
 *
 * 时间列用 getObject(col, LocalDateTime.class) 直接取，因为 MySQL 的 DATETIME 是真正的日期类型，
 * 这一点与 SQLite 族不同，差异正好被限制在行映射这几个方法里。
 */

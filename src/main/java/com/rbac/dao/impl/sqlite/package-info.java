package com.rbac.dao.impl.sqlite;

/**
 * SQLite 族的 DAO 实现与错误翻译。
 *
 * 与 MySQL 族相比，差别集中在两处，而且都很典型：
 * 一是时间列以 TEXT 存储，读出来必须自己解析，所以父类提供了 readTime；
 * 二是错误消息里只有“表名.列名”，拿不到约束名，只能按消息里的 UNIQUE、FOREIGN KEY 等片段判断类型，
 * 同时 getErrorCode 返回的扩展码并不可靠，不能单独作为判据。
 *
 * 这两处差异都收在族实现内部，上层的调用方式完全不变。
 */

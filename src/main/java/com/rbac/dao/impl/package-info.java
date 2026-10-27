package com.rbac.dao.impl;

/**
 * DAO 实现的公共部分：JDBC 机械动作、行映射接口、错误翻译接口、时间格式约定。
 *
 * 这里的每个类都不判断“当前是哪个数据库”。JdbcExecutor 只做所有族都一样的事：借还连接、绑参数、遍历结果；
 * RowMapper 与 SqlErrorTranslator 是接口，具体实现落在各族的包里。
 * 方言差异只剩三处：时间列怎么读、错误消息怎么认、连接怎么初始化，三者都由族实现吸收。
 */

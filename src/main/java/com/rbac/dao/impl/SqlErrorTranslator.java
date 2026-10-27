package com.rbac.dao.impl;

import com.rbac.exception.PersistenceException;

import java.sql.SQLException;

/**
 * 把驱动抛出的 SQLException 翻成应用层异常。
 *
 * 每族一份实现，原因很直接：只有它认识自己数据库的错误码和消息格式。
 * 如果把两族的判断写进同一个类，那个类里必然出现“当前是哪个库”的分支，
 * 等于把已经消灭掉的 if-else 又请了回来。
 *
 * 接口本身不带任何数据库类型，所以上层的 DAO 与调用方都不需要 import java.sql。
 */
public interface SqlErrorTranslator {

    /** 按该族的错误码规则翻译，返回的一定是 PersistenceException 的某个子类。 */
    PersistenceException translate(SQLException error, String sql);
}

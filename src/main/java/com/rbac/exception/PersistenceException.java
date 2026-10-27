package com.rbac.exception;

/**
 * 数据访问层统一异常根类型，上层只需 catch 它，且不必 import 任何 java.sql 的东西。
 * 继承非受检异常，避免 DAO 接口被迫声明 throws；代价是编译器不再提醒，因此 Demo 入口做一次兜底。
 *
 * 子类按失败原因划分，不要同时引入按严重程度划分，否则 catch 时会出现两个维度交叉。
 */
public class PersistenceException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** 只有消息的构造，用于没有原始 SQLException 可包装的场合。 */
    public PersistenceException(String message) {
        super(message);
    }

    /** 带原因的构造，原始异常一直保留到最外层，排查时还能看到驱动的报错。 */
    public PersistenceException(String message, Throwable cause) {
        super(message, cause);
    }
}

package com.rbac.exception;

/**
 * 库结构层面的问题：初始化脚本找不到、语法错误、执行到一半失败，或者查询时表根本不存在。
 *
 * 出现这个异常基本只有一个处理办法：先确认脚本存在并重跑初始化，
 * 所以异常消息里直接写出了“请先执行某个脚本”这样的提示。
 */
public class SchemaException extends PersistenceException {

    private static final long serialVersionUID = 1L;

    /** 结构类问题，比如表不存在、脚本执行失败。 */
    public SchemaException(String message) {
        super(message);
    }

    /** 带原因的结构异常，通常包装脚本执行时的 SQLException。 */
    public SchemaException(String message, Throwable cause) {
        super(message, cause);
    }
}

package com.rbac.service.exception;

/**
 * 业务异常的根类。
 *
 * 和持久化异常是两条线，不要混用：PersistenceException 表示“数据库那边出了问题”，
 * 是技术故障，调用方通常无能为力；BusinessException 表示“这个操作在业务上不允许”，
 * 是预期内的结果，调用方可以据此提示用户，比如用户名已被占用、角色已被禁用。
 *
 * 继承 RuntimeException 而不是受检异常，是因为业务规则几乎每个方法都可能违反，
 * 强迫每一层声明 throws 只会让签名变长，真正的处理仍然集中在上层的一个 catch 里。
 */
public class BusinessException extends RuntimeException {

    /** 只有消息的构造，用于绝大多数校验失败。消息直接展示给用户，要写成看得懂的话。 */
    public BusinessException(String message) {
        super(message);
    }

    /** 带原因的构造，用于把底层的技术异常转成业务语义之后仍然保留线索。 */
    public BusinessException(String message, Throwable cause) {
        super(message, cause);
    }
}

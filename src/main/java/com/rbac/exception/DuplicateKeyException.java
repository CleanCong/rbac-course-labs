package com.rbac.exception;

/**
 * 唯一约束冲突：用户名重复、邮箱重复，以及重复授予同一个角色或权限。
 *
 * 携带约束名之后，上层不必解析异常消息就能区分“是用户名撞了还是邮箱撞了”，
 * 这是两族错误消息格式差异被吸收掉的地方。
 */
public class DuplicateKeyException extends ConstraintViolationException {

    private static final long serialVersionUID = 1L;

    /** 约束类异常统一带出约束名，调用方不必解析消息文本就能知道撞的是哪条规则。 */
    public DuplicateKeyException(String message, String constraintName, Throwable cause) {
        super(message, constraintName, cause);
    }
}

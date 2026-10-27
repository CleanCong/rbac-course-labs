package com.rbac.exception;

/**
 * CHECK 约束冲突。本实验里有两处会触发：status 不在 0、1 之内，以及 email 为空串。
 *
 * 这类错误说明输入本身不合法，上层应当把它翻成“请检查输入”，重试没有意义。
 */
public class CheckViolationException extends ConstraintViolationException {

    private static final long serialVersionUID = 1L;

    /** 约束类异常统一带出约束名，调用方不必解析消息文本就能知道撞的是哪条规则。 */
    public CheckViolationException(String message, String constraintName, Throwable cause) {
        super(message, constraintName, cause);
    }
}

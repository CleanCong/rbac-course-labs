package com.rbac.exception;

/**
 * 外键约束冲突：插入子行时引用的主体不存在，或删除父行时仍有子行指向它。
 *
 * 本实验的表都声明了级联删除，所以删除父行不会报这个错，
 * 它只会以“插入”的形态出现，例如给不存在的用户分配角色。
 */
public class ForeignKeyViolationException extends ConstraintViolationException {

    private static final long serialVersionUID = 1L;

    /** 约束类异常统一带出约束名，调用方不必解析消息文本就能知道撞的是哪条规则。 */
    public ForeignKeyViolationException(String message, String constraintName, Throwable cause) {
        super(message, constraintName, cause);
    }
}

package com.rbac.exception;

/**
 * 违反非空约束。
 *
 * 正常流程里几乎不该出现：实体构造器已经要求必填字段必须有值，
 * 一旦抛出，多半是程序缺陷或有人手工改过数据库。
 */
public class NotNullViolationException extends ConstraintViolationException {

    private static final long serialVersionUID = 1L;

    /** 约束类异常统一带出约束名，调用方不必解析消息文本就能知道撞的是哪条规则。 */
    public NotNullViolationException(String message, String constraintName, Throwable cause) {
        super(message, constraintName, cause);
    }
}

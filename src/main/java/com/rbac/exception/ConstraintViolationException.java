package com.rbac.exception;

/**
 * 违反数据库约束的异常基类，不直接实例化。
 *
 * 携带被违反的约束名，让上层判断"是哪个约束"时不必解析异常消息——
 * 这正是两族差异要被吸收掉的地方。
 *
 * 四个子类分别对应唯一、外键、检查、非空，共同的属性是“哪个约束被撞了”。
 */
public abstract class ConstraintViolationException extends PersistenceException {

    private static final long serialVersionUID = 1L;

    /**
     * 被违反的约束名。MySQL 能从错误消息里取到；
     * SQLite 不提供约束名，此时退化为"表名.列名"，也可能为 null。
     */
    private final String constraintName;

    protected ConstraintViolationException(String message, String constraintName, Throwable cause) {
        super(message, cause);
        this.constraintName = constraintName;
    }

    public String getConstraintName() {
        return constraintName;
    }
}

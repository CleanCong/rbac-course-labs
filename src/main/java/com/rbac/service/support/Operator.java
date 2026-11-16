package com.rbac.service.support;

/**
 * 操作人快照：这次动作是谁发起的。
 *
 * 只带主键与名称，不带 User 实体。事件和审计需要的是“当时是谁”，
 * 不是“现在这个账号还存不存在”，所以没有必要持有整行数据。
 */
public final class Operator {

    /** 操作人主键。系统自动执行时为 null。 */
    private final Long id;

    /** 操作人名称。系统自动执行时为 system。 */
    private final String name;

    /** 构造一个操作人。 */
    public Operator(Long id, String name) {
        this.id = id;
        this.name = name == null || name.trim().isEmpty() ? "system" : name;
    }

    /** 系统身份，用于定时任务、初始化数据这类没有登录用户的场景。 */
    public static Operator system() {
        return new Operator(null, "system");
    }

    /** 取主键。 */
    public Long getId() {
        return id;
    }

    /** 取名称。 */
    public String getName() {
        return name;
    }

    /** 调试输出。 */
    @Override
    public String toString() {
        return name + (id == null ? "" : "(" + id + ")");
    }
}

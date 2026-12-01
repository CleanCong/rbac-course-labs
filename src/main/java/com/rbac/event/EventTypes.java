package com.rbac.event;

/**
 * 事件类型常量。
 *
 * 用常量而不是在各处写字符串，原因是监听器要靠类型做分支：
 * 拼错一个字母不会报错，只会让某类告警静默失效，这种问题很难查。
 */
public final class EventTypes {

    /** 登录成功。 */
    public static final String LOGIN_SUCCESS = "LOGIN_SUCCESS";
    /** 登录失败，详情里的 reason 说明原因。 */
    public static final String LOGIN_FAILURE = "LOGIN_FAILURE";

    /** 权限被授予。 */
    public static final String PERMISSION_ASSIGN = "PERMISSION_ASSIGN";
    /** 权限被整体收回。 */
    public static final String PERMISSION_REVOKE = "PERMISSION_REVOKE";

    /** 角色创建。 */
    public static final String ROLE_CREATE = "ROLE_CREATE";
    /** 角色修改，含启用与禁用。 */
    public static final String ROLE_UPDATE = "ROLE_UPDATE";
    /** 角色删除。 */
    public static final String ROLE_DELETE = "ROLE_DELETE";
    /** 角色分配给用户。 */
    public static final String ROLE_ASSIGN = "ROLE_ASSIGN";
    /** 用户的角色被整体清空。 */
    public static final String ROLE_REVOKE = "ROLE_REVOKE";

    /**
     * 安全审计：API 访问的允许、拒绝或未认证。
     *
     * 具体结果放在 details.result 里，不再拆成多个事件类型。这样
     * audit_log.findByType("SECURITY_AUDIT") 一次就能拿到全部安全记录。
     */
    public static final String SECURITY_AUDIT = "SECURITY_AUDIT";

    /** 常量类，不需要实例。 */
    private EventTypes() {
    }
}

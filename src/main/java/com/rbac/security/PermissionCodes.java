package com.rbac.security;

/**
 * 安全层使用的权限码常量。
 *
 * 值必须与 permissions 表里的 perm_code 一致。集中成常量是为了让注解、静态代理和
 * 映射表引用同一份字符串，避免“注解写 user:read、映射表写 user:view”这种拼写漂移。
 */
public final class PermissionCodes {

    /** 查看用户。 */
    public static final String USER_READ = "user:read";
    /** 删除用户。 */
    public static final String USER_DELETE = "user:delete";
    /** 新增用户。 */
    public static final String USER_ADD = "user:add";
    /** 修改用户、启用/禁用用户。 */
    public static final String USER_UPDATE = "user:update";

    /** 查看角色。 */
    public static final String ROLE_READ = "role:read";
    /** 新增角色。 */
    public static final String ROLE_ADD = "role:add";
    /** 修改角色、启用/禁用角色。 */
    public static final String ROLE_UPDATE = "role:update";
    /** 删除角色。 */
    public static final String ROLE_DELETE = "role:delete";
    /** 分配角色权限。 */
    public static final String ROLE_ASSIGN = "role:assign";

    /** 查看权限。 */
    public static final String PERM_READ = "perm:read";
    /** 分配用户角色。 */
    public static final String PERM_ASSIGN = "perm:assign";

    /**
     * 查看审计日志。
     *
     * 单独一个码，不复用 perm:read：权限树是配置面，审计日志是行为面，
     * 两类资源混用同一个码会让"能看权限树就能看全部操作记录"，
     * 违反最小权限，也让审计员与权限管理员无法分开授权。
     */
    public static final String AUDIT_READ = "audit:read";

    /** 常量类，不需要实例。 */
    private PermissionCodes() {
    }
}

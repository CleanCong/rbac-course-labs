package com.rbac.model;

/**
 * 一条角色授权记录：某个权限，授予还是拒绝。
 *
 * 单独一个类是因为"权限"和"这个角色对它的态度"是两件事。
 * 权限节点只说明系统里有哪些权限，同一条权限对不同角色可以是不同的态度：
 * 角色 A 授予、角色 B 拒绝。把状态挂在 Permission 上会让一次修改影响所有角色。
 *
 * 这条记录来自 role_permissions 表的一行，effect 列决定 denied 的取值。
 */
public final class PermissionGrant {

    /** 被授予或拒绝的权限。 */
    private final Permission permission;

    /** true 表示明确拒绝，false 表示授予。 */
    private final boolean denied;

    /** 构造一条授权记录。 */
    public PermissionGrant(Permission permission, boolean denied) {
        this.permission = permission;
        this.denied = denied;
    }

    /** 取权限本身。 */
    public Permission getPermission() {
        return permission;
    }

    /** 是否为明确拒绝。 */
    public boolean isDenied() {
        return denied;
    }

    /** 是否为授予。语义上是 isDenied 的反面，单独留一个方法是为了让调用处读起来顺。 */
    public boolean isGranted() {
        return !denied;
    }

    /** 调试输出。 */
    @Override
    public String toString() {
        return (denied ? "DENY " : "GRANT ") + permission.getPermCode();
    }
}

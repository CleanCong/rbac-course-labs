package com.rbac.pattern.composite;

import java.util.List;

/**
 * 安全式的叶子节点：一条具体权限，下面不能再挂东西。
 *
 * 与透明式的 {@link SinglePermission} 相比，它少了 add 和 remove 两个方法——
 * 不是因为不想实现，而是接口里根本没有这两个方法。
 *
 * 这就是安全式的好处：叶子身上不会出现“调用就抛异常”的方法，
 * 任何拿到 SinglePermissionSafe 的代码都不可能做错事。
 */
public final class SinglePermissionSafe extends AbstractPermissionSafe {

    /** 权限码，如 user:add。 */
    private final String permCode;

    /** 权限显示名。 */
    private final String permName;

    /** 一条权限由权限码与显示名构成，码不允许为空。 */
    public SinglePermissionSafe(String permCode, String permName) {
        this(permCode, permName, false);
    }

    /** 带覆盖标记的构造。 */
    public SinglePermissionSafe(String permCode, String permName, boolean overrideParent) {
        super(overrideParent);
        if (permCode == null || permCode.trim().isEmpty()) {
            throw new IllegalArgumentException("权限码不能为空");
        }
        this.permCode = permCode;
        this.permName = permName;
    }

    /** 取权限码。 */
    @Override
    public String getPermCode() {
        return permCode;
    }

    /** 取显示名。 */
    @Override
    public String getPermName() {
        return permName;
    }

    /** 叶子只比自己。 */
    @Override
    public boolean checkPermission(String permCode) {
        return permCode != null && this.permCode.equals(permCode);
    }

    /** 叶子没有子节点，返回空列表。 */
    @Override
    public List<PermissionComponentSafe> getChildren() {
        return List.of();
    }

    /** 收集结果只有自己。 */
    @Override
    public List<String> collectCodes() {
        return List.of(permCode);
    }

    /** 调试用。 */
    @Override
    public String toString() {
        return "SinglePermissionSafe{" + permCode + '}';
    }
}

package com.rbac.pattern.composite;

import java.util.List;

/**
 * 叶子节点：一条具体的权限，下面不能再挂东西。
 *
 * 对应 permissions 表里的一行，code 就是该行的 perm_code。
 * 它只回答一个问题——给定的权限码是不是我自己。
 */
public final class SinglePermission implements PermissionComponent {

    /** 权限码，如 user:add。这是权限判定唯一认可的值。 */
    private final String code;

    /** 权限显示名，如“新增用户”。 */
    private final String name;

    /** 一条权限由权限码与显示名构成，两者都不允许为空。 */
    public SinglePermission(String code, String name) {
        if (code == null || code.trim().isEmpty()) {
            throw new IllegalArgumentException("权限码不能为空");
        }
        this.code = code;
        this.name = name;
    }

    /** 取权限码。 */
    @Override
    public String getCode() {
        return code;
    }

    /** 取显示名。 */
    @Override
    public String getName() {
        return name;
    }

    /** 叶子节点只比自己，没有子树可递归。 */
    @Override
    public boolean checkPermission(String permCode) {
        return permCode != null && code.equals(permCode);
    }

    /** 自己就是最末一级，收集结果只有本身。 */
    @Override
    public List<String> collectCodes() {
        return List.of(code);
    }

    /** 调试用，输出形如 SinglePermission{user:add}。 */
    @Override
    public String toString() {
        return "SinglePermission{" + code + '}';
    }
}

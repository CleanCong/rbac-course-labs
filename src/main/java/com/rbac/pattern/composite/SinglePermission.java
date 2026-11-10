package com.rbac.pattern.composite;

import java.util.List;

/**
 * 叶子节点：一条具体的权限，下面不能再挂东西。
 *
 * 对应 permissions 表里的一条叶子记录，permCode 就是该行的 perm_code，如 user:add。
 *
 * 它是透明式组合模式里“代价”的承担者：接口上有 add 和 remove，但它做不到，
 * 只能抛异常。客户端如果在叶子上误调了这两个方法，运行时会立刻报错，
 * 而不是悄悄什么都不做——后者更难排查。
 */
public final class SinglePermission extends AbstractPermission {

    /** 权限码，如 user:add。权限判定唯一认可的值。 */
    private final String permCode;

    /** 权限显示名，如“新增用户”。 */
    private final String permName;

    /** 一条权限由权限码与显示名构成，码不允许为空。 */
    public SinglePermission(String permCode, String permName) {
        this(permCode, permName, false);
    }

    /** 带覆盖标记的构造：叶子也可以切断父级下传，比如“这个角色能管用户，但不能删”。 */
    public SinglePermission(String permCode, String permName, boolean overrideParent) {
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

    /** 叶子节点只比自己，没有子树可递归。 */
    @Override
    public boolean checkPermission(String permCode) {
        return permCode != null && this.permCode.equals(permCode);
    }

    /** 叶子不能有子节点。抛异常而不是静默忽略，让误用立刻暴露。 */
    @Override
    public void add(PermissionComponent component) {
        throw new UnsupportedOperationException("叶子节点不支持添加子节点：" + permCode);
    }

    /** 叶子没有子节点可移除。 */
    @Override
    public void remove(PermissionComponent component) {
        throw new UnsupportedOperationException("叶子节点不支持移除子节点：" + permCode);
    }

    /** 返回空列表而不是 null，调用方可以放心地 for 循环。 */
    @Override
    public List<PermissionComponent> getChildren() {
        return List.of();
    }

    /** 自己就是最末一级，收集结果只有本身。 */
    @Override
    public List<String> collectCodes() {
        return List.of(permCode);
    }

    /** 调试用，输出形如 SinglePermission{user:add}。 */
    @Override
    public String toString() {
        return "SinglePermission{" + permCode + '}';
    }
}

package com.rbac.pattern.composite;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * 容器节点：一组权限，可以继续往下挂叶子或其他容器。
 *
 * 对应 permissions 表里的一个 resource，比如 user 下面挂着 user:read、user:add 等。
 * 它把“逐个问一遍”这件事收在自己身上：调用方只问一次，递归由节点自己完成，
 * 将来树的层数从两层变成三层，调用方的代码一行都不用改。
 *
 * 树构建完成后视为只读。本类没有做并发控制，因为构建发生在服务初始化阶段，
 * 之后只有查询；如果将来要支持运行期改权限，应当重建整棵树再替换引用，而不是就地修改。
 */
public final class PermissionGroup implements PermissionComponent {

    /** 节点标识，如 user。也是这一组权限共同的父权限码。 */
    private final String code;

    /** 节点显示名，如“用户管理”。 */
    private final String name;

    /** 子节点。用 ArrayList 而不是 Set：树的顺序应当稳定，便于输出与比对。 */
    private final List<PermissionComponent> children = new ArrayList<>();

    /** 一组权限由标识与显示名构成。 */
    public PermissionGroup(String code, String name) {
        if (code == null || code.trim().isEmpty()) {
            throw new IllegalArgumentException("分组标识不能为空");
        }
        this.code = code;
        this.name = name;
    }

    /** 取分组标识，它同时充当这一组的父权限码。 */
    @Override
    public String getCode() {
        return code;
    }

    /** 取显示名。 */
    @Override
    public String getName() {
        return name;
    }

    /**
     * 挂子节点。
     *
     * 这里不接受 null 也不接受重复挂载：null 会在递归时变成空指针，
     * 同一个节点挂两次会让 collectCodes 出现重复项，而重复项会一路传到用户权限集合里。
     */
    @Override
    public void add(PermissionComponent child) {
        Objects.requireNonNull(child, "子节点不能为空");
        if (children.contains(child)) {
            return;
        }
        children.add(child);
    }

    /**
     * 先比自己的标识，再逐个问子节点。
     *
     * 先比自己是必要的：分组本身也是一个权限节点（拥有 user 组即拥有 user 这个父权限），
     * 如果只往下递归，checkPermission("user") 就会返回 false。
     */
    @Override
    public boolean checkPermission(String permCode) {
        if (permCode == null) {
            return false;
        }
        if (code.equals(permCode)) {
            return true;
        }
        for (PermissionComponent child : children) {
            if (child.checkPermission(permCode)) {
                return true;
            }
        }
        return false;
    }

    /** 收集自己与整棵子树的权限码。顺序是“父在前、子在后”，便于输出时看出层级。 */
    @Override
    public List<String> collectCodes() {
        List<String> codes = new ArrayList<>();
        codes.add(code);
        for (PermissionComponent child : children) {
            codes.addAll(child.collectCodes());
        }
        return codes;
    }

    /** 返回子节点快照，防止外部拿到内部集合同步修改。 */
    public List<PermissionComponent> getChildren() {
        return Collections.unmodifiableList(children);
    }

    /** 调试用，输出形如 PermissionGroup{user, 4 个子节点}。 */
    @Override
    public String toString() {
        return "PermissionGroup{" + code + ", " + children.size() + " 个子节点}";
    }
}

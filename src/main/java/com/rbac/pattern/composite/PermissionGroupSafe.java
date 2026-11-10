package com.rbac.pattern.composite;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;

/**
 * 安全式的组节点：一组权限，可以继续往下挂。
 *
 * 关键差别在方法的位置：add 和 remove 是这个类自己的方法，
 * 不在 {@link PermissionComponentSafe} 接口上。所以它们只对“已经确认是组”的对象可用，
 * 编译器会替你把住这道关。
 *
 * 客户端因此要写成这样：
 *
 * <pre>
 *   PermissionGroupSafe group = new PermissionGroupSafe("user", "用户管理");
 *   group.add(new SinglePermissionSafe("user:add", "新增用户"));   // 直接，因为类型明确
 * </pre>
 *
 * 而遍历一棵安全式的树时，拿到的是 PermissionComponentSafe，
 * 想往下加节点必须先转型，这就是安全式的客户端复杂度所在。
 */
public final class PermissionGroupSafe extends AbstractPermissionSafe {

    /** 节点标识，如 user。 */
    private final String permCode;

    /** 显示名。 */
    private final String permName;

    /** 子节点。 */
    private final List<PermissionComponentSafe> children = new ArrayList<>();

    /** 一组权限由标识与显示名构成。 */
    public PermissionGroupSafe(String permCode, String permName) {
        this(permCode, permName, false);
    }

    /** 带覆盖标记的构造。 */
    public PermissionGroupSafe(String permCode, String permName, boolean overrideParent) {
        super(overrideParent);
        if (permCode == null || permCode.trim().isEmpty()) {
            throw new IllegalArgumentException("分组标识不能为空");
        }
        this.permCode = permCode;
        this.permName = permName;
    }

    /** 取分组标识。 */
    @Override
    public String getPermCode() {
        return permCode;
    }

    /** 取显示名。 */
    @Override
    public String getPermName() {
        return permName;
    }

    /**
     * 挂子节点。这个方法不在接口上，只对组开放。
     *
     * 与透明式同理：拒绝 null、拒绝重复、建立父引用。
     */
    public void add(PermissionComponentSafe component) {
        Objects.requireNonNull(component, "子节点不能为空");
        if (!(component instanceof AbstractPermissionSafe)) {
            throw new IllegalArgumentException("不能挂载不同体系的节点：" + component.getPermCode());
        }
        if (children.contains(component)) {
            return;
        }
        ((AbstractPermissionSafe) component).linkTo(this);
        children.add(component);
    }

    /** 移除子节点。同样不在接口上。 */
    public void remove(PermissionComponentSafe component) {
        if (component == null) {
            return;
        }
        if (children.remove(component)) {
            ((AbstractPermissionSafe) component).linkTo(null);
        }
    }

    /** 返回子节点快照。 */
    @Override
    public List<PermissionComponentSafe> getChildren() {
        return List.copyOf(children);
    }

    /** 先比自己的标识，再递归问子节点。 */
    @Override
    public boolean checkPermission(String permCode) {
        if (permCode == null) {
            return false;
        }
        Deque<PermissionComponentSafe> stack = new ArrayDeque<>();
        stack.push(this);
        while (!stack.isEmpty()) {
            PermissionComponentSafe node = stack.pop();
            if (permCode.equals(node.getPermCode())) {
                return true;
            }
            for (PermissionComponentSafe child : node.getChildren()) {
                stack.push(child);
            }
        }
        return false;
    }

    /** 收集自己与整棵子树。 */
    @Override
    public List<String> collectCodes() {
        List<String> codes = new ArrayList<>();
        Deque<PermissionComponentSafe> stack = new ArrayDeque<>();
        stack.push(this);
        while (!stack.isEmpty()) {
            PermissionComponentSafe node = stack.pop();
            codes.add(node.getPermCode());
            List<PermissionComponentSafe> nodeChildren = node.getChildren();
            for (int i = nodeChildren.size() - 1; i >= 0; i--) {
                stack.push(nodeChildren.get(i));
            }
        }
        return codes;
    }

    /** 调试用。 */
    @Override
    public String toString() {
        return "PermissionGroupSafe{" + permCode + ", " + children.size() + " 个子节点}";
    }
}

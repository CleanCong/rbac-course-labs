package com.rbac.pattern.composite;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;

/**
 * 组节点：一组权限，可以继续往下挂叶子或其他组。
 *
 * 对应 permissions 表里的一条组记录，如 user 这一组，下面挂着 user:read、user:add 等。
 *
 * 递归收藏在这个类里：调用方只问一次 {@code checkPermission}，
 * 组会先比自己的标识，再逐个问子节点，子节点如果还是组就继续往下问。
 * 树有几层，调用方的代码都不用改。
 *
 * 树构建完成后视为只读。这个类没有做并发控制，因为构建发生在服务初始化阶段，
 * 之后只有查询。将来若要支持运行期改权限，应当重建整棵树再替换引用，而不是就地修改。
 */
public final class PermissionGroup extends AbstractPermission {

    /** 节点标识，如 user。组节点同时也是这一组权限共同的父权限码。 */
    private final String permCode;

    /** 节点显示名，如“用户管理”。 */
    private final String permName;

    /** 子节点。用 ArrayList 而不是 Set：树的顺序要稳定，便于输出与比对。 */
    private final List<PermissionComponent> children = new ArrayList<>();

    /** 一组权限由标识与显示名构成，标识不能为空。 */
    public PermissionGroup(String permCode, String permName) {
        this(permCode, permName, false);
    }

    /** 带覆盖标记的构造：组也可以被切断，切开之后整棵子树都不再接收祖先的授权。 */
    public PermissionGroup(String permCode, String permName, boolean overrideParent) {
        super(overrideParent);
        if (permCode == null || permCode.trim().isEmpty()) {
            throw new IllegalArgumentException("分组标识不能为空");
        }
        this.permCode = permCode;
        this.permName = permName;
    }

    /** 取分组标识，它同时充当这一组子权限的父权限码。 */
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
     * 挂子节点。
     *
     * 三件事按顺序做：拒绝 null、拒绝重复挂载、建立反向的父引用。
     *
     * 拒绝重复挂载是因为同一个对象挂两次会让 collectCodes 出现重复项，
     * 而重复项会一路传到用户的权限集合里，最后表现为“这个人有两条一样的权限”。
     * 这里用引用相等判断，不覆写 equals：树里出现两个内容相同的不同节点是允许的。
     *
     * 父引用是给 getPermissionPath 用的。挂载时顺手记下，卸下时清空，
     * 保证路径永远与当前树结构一致。
     */
    @Override
    public void add(PermissionComponent component) {
        Objects.requireNonNull(component, "子节点不能为空");
        if (!(component instanceof AbstractPermission)) {
            // 透明式与安全式是两套体系，节点不能跨体系挂载，否则路径回推会转不过去
            throw new IllegalArgumentException("不能挂载不同体系的节点：" + component.getPermCode());
        }
        if (children.contains(component)) {
            return;
        }
        ((AbstractPermission) component).linkTo(this);
        children.add(component);
    }

    /**
     * 移除子节点。
     *
     * 不在树里的节点调用它不会报错，因为“确保它不存在”这个目标已经达成了。
     * 移除成功后要把被摘下来那个节点的父引用清空，否则它会带着一条指向旧树的路径。
     */
    @Override
    public void remove(PermissionComponent component) {
        if (component == null) {
            return;
        }
        if (children.remove(component)) {
            ((AbstractPermission) component).linkTo(null);
        }
    }

    /** 返回子节点快照，外部拿到的是副本，改不动内部的列表。 */
    @Override
    public List<PermissionComponent> getChildren() {
        return List.copyOf(children);
    }

    /**
     * 在自己的子树里找这个权限码。
     *
     * 用显式栈而不是递归：深度只受堆内存限制，不会因为权限树过深把线程栈撑爆。
     * 栈里存的是节点引用，叶子节点的 getChildren 返回空列表，所以不需要区分类型。
     *
     * 先比自己是必要的：组本身也是一个权限节点（拥有 user 组即拥有 user 这个父权限）。
     * 如果只往下走，checkPermission("user") 就会返回 false。
     */
    @Override
    public boolean checkPermission(String permCode) {
        if (permCode == null) {
            return false;
        }
        Deque<PermissionComponent> stack = new ArrayDeque<>();
        stack.push(this);
        while (!stack.isEmpty()) {
            PermissionComponent node = stack.pop();
            if (permCode.equals(node.getPermCode())) {
                return true;
            }
            for (PermissionComponent child : node.getChildren()) {
                stack.push(child);
            }
        }
        return false;
    }

    /**
     * 收集自己与整棵子树的权限码，顺序是“父在前、子在后”。
     *
     * 迭代版要保持这个顺序，压栈时得把子节点逆序放进去——栈是后进先出，
     * 正序压进去出来就反了。这一点是从递归改成迭代时最容易漏的地方，
     * 漏了不会报错，只是输出顺序变了，两族比对时才会发现对不上。
     */
    @Override
    public List<String> collectCodes() {
        List<String> codes = new ArrayList<>();
        Deque<PermissionComponent> stack = new ArrayDeque<>();
        stack.push(this);
        while (!stack.isEmpty()) {
            PermissionComponent node = stack.pop();
            codes.add(node.getPermCode());
            List<PermissionComponent> nodeChildren = node.getChildren();
            for (int i = nodeChildren.size() - 1; i >= 0; i--) {
                stack.push(nodeChildren.get(i));
            }
        }
        return codes;
    }

    /** 调试用，输出形如 PermissionGroup{user, 4 个子节点}。 */
    @Override
    public String toString() {
        return "PermissionGroup{" + permCode + ", " + children.size() + " 个子节点}";
    }
}

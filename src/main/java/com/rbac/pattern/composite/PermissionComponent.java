package com.rbac.pattern.composite;

import java.util.List;

/**
 * 权限组件接口（透明式组合模式）。
 *
 * 透明式的含义是：客户端拿到的不管是单个权限还是一整组权限，看到的方法完全一样。
 * 加子节点、移子节点、查子节点这些只有组才做得到的事，也写在接口里，
 * 由叶子节点在实现时抛异常——代价就是叶子身上有它做不到的方法，
 * 收益是客户端一行类型判断都不用写。
 *
 * 与之相对的安全式在 {@link PermissionComponentSafe} 里，那个接口不含 add/remove。
 *
 * 接口声明为 sealed，只允许 {@link AbstractPermission} 这一支实现。这样组节点挂载
 * 子节点时可以直接转换，不需要 instanceof；安全式实现的是另一个接口，编译期就传不进来。
 */
public sealed interface PermissionComponent permits AbstractPermission {

    /** 节点标识。组节点是资源名（如 user），叶子节点是权限码（如 user:add）。 */
    String getPermCode();

    /** 节点显示名。 */
    String getPermName();

    /**
     * 判断本节点或其子树里是否存在该权限码。
     *
     * 组节点先比自己的标识，再逐个问子节点；叶子节点只比自己。
     * 递归由节点自己完成，调用方不需要知道树有多深。
     * 传 null 一律返回 false，不抛异常。
     */
    boolean checkPermission(String permCode);

    /**
     * 挂一个子节点。
     *
     * 只有组节点实现得有意义，叶子节点调用会抛 UnsupportedOperationException。
     * 这就是透明式的代价：接口上有这个方法，但一半的实现用不了。
     */
    void add(PermissionComponent component);

    /** 移除一个子节点。叶子节点同样抛异常。 */
    void remove(PermissionComponent component);

    /** 子节点列表。叶子节点返回空列表，而不是 null。 */
    List<PermissionComponent> getChildren();

    /**
     * 从根到当前节点的权限码路径，如 [system, user, user:add]。
     *
     * 拼起来就是 system:user:add 这样的完整路径，用于权限继承：
     * 判断继承关系时要知道一个节点挂在哪些祖先下面，而不是只看自己。
     */
    List<String> getPermissionPath();

    /**
     * 收集本节点及其子树的全部权限码。
     *
     * 这个不在手册的七个核心方法里，是本项目额外加的：统计节点数、
     * 把整棵树摊平成集合都要用它。放在接口上是为了让调用方拿到的
     * 不管是叶子还是组，都能直接要一份自己的码。
     */
    List<String> collectCodes();

    /**
     * 本节点在路径里占的那一段。
     *
     * 组节点就是自己的标识，如 system；叶子节点是动作名，如 user:add 里的 add。
     * 这样 [system, user, user:add] 拼出来正好是 system:user:add，
     * 与手册里给的路径样例一致。
     */
    default String getPathSegment() {
        String code = getPermCode();
        if (code == null) {
            return "";
        }
        int colon = code.lastIndexOf(':');
        return colon < 0 ? code : code.substring(colon + 1);
    }

    /**
     * 从根到当前节点的完整路径，如 system:user:add。
     *
     * 由 getPermissionPath() 的节点标识列表拼出来，最后一段换成路径段：
     * 前面的都是组，标识本身就是段名；最后一段可能是叶子，要取动作而不是整个权限码。
     */
    default String getFullPath() {
        List<String> path = getPermissionPath();
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < path.size() - 1; i++) {
            text.append(path.get(i)).append(':');
        }
        return text.append(getPathSegment()).toString();
    }

    /**
     * 本节点是否切断父级授权下传。
     *
     * 为 true 时，从祖先继承下来的授权到这一支就断了，它自己和子树都收不到。
     * 只影响继承这一条路径，不代表"明确禁止"——直接授予它仍然是生效的。
     */
    boolean isOverrideParent();
}

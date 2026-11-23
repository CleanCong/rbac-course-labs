package com.rbac.pattern.composite;

import java.util.List;

/**
 * 权限组件接口（安全式组合模式）。
 *
 * 和 {@link PermissionComponent} 唯一的区别是：这里没有 add 和 remove。
 *
 * 这样一来，叶子节点身上就不存在它做不到的方法，类型是安全的——
 * 编译器保证你不可能对一个叶子调用“加子节点”。
 * 代价是客户端想往树上挂东西时，必须先确认手里的是组，也就是要向下转型：
 *
 * <pre>
 *   PermissionComponentSafe node = ...;
 *   if (node instanceof PermissionGroupSafe) {
 *       ((PermissionGroupSafe) node).add(child);
 *   }
 * </pre>
 *
 * 这段 instanceof 是安全式无法避免的，也是两种模式最本质的差别：
 * 透明式把类型判断从客户端赶到了叶子节点的异常里，安全式把它留在了客户端。
 *
 * 接口本身声明为 sealed，只允许 {@link AbstractPermissionSafe} 这一支实现，
 * 因此组节点内部挂载时可以直接转换，不需要再判断一次体系。
 */
public sealed interface PermissionComponentSafe permits AbstractPermissionSafe {

    /** 节点标识。组节点是资源名，叶子节点是权限码。 */
    String getPermCode();

    /** 节点显示名。 */
    String getPermName();

    /** 判断本节点或其子树里是否存在该权限码。递归规则与透明式一致。 */
    boolean checkPermission(String permCode);

    /**
     * 子节点列表。
     *
     * 注意这个方法留在接口里：查询子节点是只读操作，任何节点都能安全地回答
     * （叶子返回空列表）。移出去的是会改变结构的 add 和 remove。
     */
    List<PermissionComponentSafe> getChildren();

    /** 从根到当前节点的权限码路径。 */
    List<String> getPermissionPath();

    /** 收集本节点及其子树的全部权限码。 */
    List<String> collectCodes();

    /** 本节点在路径里占的那一段。组是标识，叶子是动作名。 */
    default String getPathSegment() {
        String code = getPermCode();
        if (code == null) {
            return "";
        }
        int colon = code.lastIndexOf(':');
        return colon < 0 ? code : code.substring(colon + 1);
    }

    /** 从根到当前节点的完整路径，如 system:user:add。 */
    default String getFullPath() {
        List<String> path = getPermissionPath();
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < path.size() - 1; i++) {
            text.append(path.get(i)).append(':');
        }
        return text.append(getPathSegment()).toString();
    }

    /** 本节点是否切断父级授权下传。语义与透明式完全一致。 */
    boolean isOverrideParent();
}

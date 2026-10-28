package com.rbac.pattern.composite;

import java.util.List;

/**
 * 权限树的节点。
 *
 * 组合模式的关键就在这个接口上：叶子节点和容器节点实现同一套方法，
 * 调用方拿到的不管是单个权限还是一整棵子树，用的都是下面这四个操作，
 * 不需要先判断“这是不是一组权限”再决定怎么处理。
 *
 * 本项目里节点的来源很直接：permissions 表的 resource 列当容器节点，
 * 每条具体权限当叶子。这样不需要给表加父子字段，也能得到一棵有层次的树。
 */
public interface PermissionComponent {

    /** 节点标识。容器节点是资源名（如 user），叶子节点是权限码（如 user:add）。 */
    String getCode();

    /** 节点显示名，用于界面展开与日志。 */
    String getName();

    /**
     * 判断本节点或其子树里是否存在该权限码。
     *
     * 容器节点会递归往下找，叶子节点只比自己。
     * 传 null 一律返回 false，不抛异常：调用方拿到空参数通常是上游漏填，
     * 判成“没有这个权限”比让整个请求失败更稳妥。
     */
    boolean checkPermission(String permCode);

    /**
     * 收集本节点及其子树的全部权限码。
     *
     * 用于权限继承：用户拥有某个叶子权限时，它所属的资源节点也随之生效，
     * 所以这里把容器的 code 与叶子的 code 一起返回，上层直接并进结果集。
     */
    List<String> collectCodes();

    /**
     * 挂一个子节点。
     *
     * 只有容器节点实现它。放在接口里是为了让构建树的代码不必逐个向下转型，
     * 叶子节点调用时抛异常——往单个权限下面挂东西属于结构错误，越早暴露越好。
     */
    default void add(PermissionComponent child) {
        throw new UnsupportedOperationException("叶子节点不能再挂子节点：" + getCode());
    }
}

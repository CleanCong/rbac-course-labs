package com.rbac.pattern.composite;

import com.rbac.model.Permission;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 权限树构建器：把从数据库读出来的平铺记录组装成树。
 *
 * 支持两种模式各建一棵，逻辑完全相同，只是节点类型不同。
 * 放在组合模式包里而不是业务层里，是因为“怎么把记录拼成树”属于树结构本身的知识，
 * 换一个业务（菜单、部门、分类）也是同一套算法，只是数据来源不同。
 *
 * 建树要三遍扫描，原因很实在：建节点时必须先知道它有没有子节点，
 * 才能决定该建成组还是叶子，而“有没有子节点”只有把全部数据看一遍才知道。
 */
public final class PermissionTreeBuilder {

    /** 工具类，不需要实例。 */
    private PermissionTreeBuilder() {
    }

    /**
     * 建一棵透明式的树。
     *
     * 只有一条根时直接返回它；有多条根时用一个虚拟节点收在一起，
     * 保证返回值永远是一棵树而不是一组树。
     */
    public static PermissionComponent build(List<Permission> all) {
        if (all == null || all.isEmpty()) {
            throw new IllegalStateException("权限表为空，无法构建权限树");
        }
        Set<Long> parentIds = collectParentIds(all);

        Map<Long, PermissionComponent> byId = new LinkedHashMap<>();
        for (Permission permission : all) {
            // override 标记在建树时就带上，校验和权限计算都靠它决定要不要往下走
            byId.put(permission.getId(), parentIds.contains(permission.getId())
                    ? new PermissionGroup(permission.getPermCode(), permission.getPermName(),
                            permission.isOverrideParent())
                    : new SinglePermission(permission.getPermCode(), permission.getPermName(),
                            permission.isOverrideParent()));
        }

        List<PermissionComponent> roots = new ArrayList<>();
        for (Permission permission : all) {
            PermissionComponent node = byId.get(permission.getId());
            if (permission.isRoot()) {
                roots.add(node);
                continue;
            }
            PermissionComponent parent = byId.get(permission.getParentId());
            if (parent == null) {
                throw new IllegalStateException("权限 " + permission.getPermCode()
                        + " 的父节点 " + permission.getParentId() + " 不存在");
            }
            parent.add(node);
        }

        if (roots.size() == 1) {
            return roots.get(0);
        }
        PermissionGroup virtualRoot = new PermissionGroup("root", "系统权限根节点");
        for (PermissionComponent root : roots) {
            virtualRoot.add(root);
        }
        return virtualRoot;
    }

    /** 建一棵安全式的树。结构与上面的完全一致，只是节点类型换成 Safe 那一套。 */
    public static PermissionComponentSafe buildSafe(List<Permission> all) {
        if (all == null || all.isEmpty()) {
            throw new IllegalStateException("权限表为空，无法构建权限树");
        }
        Set<Long> parentIds = collectParentIds(all);

        Map<Long, PermissionComponentSafe> byId = new LinkedHashMap<>();
        for (Permission permission : all) {
            byId.put(permission.getId(), parentIds.contains(permission.getId())
                    ? new PermissionGroupSafe(permission.getPermCode(), permission.getPermName(),
                            permission.isOverrideParent())
                    : new SinglePermissionSafe(permission.getPermCode(), permission.getPermName(),
                            permission.isOverrideParent()));
        }

        List<PermissionComponentSafe> roots = new ArrayList<>();
        for (Permission permission : all) {
            PermissionComponentSafe node = byId.get(permission.getId());
            if (permission.isRoot()) {
                roots.add(node);
                continue;
            }
            PermissionComponentSafe parent = byId.get(permission.getParentId());
            if (parent == null) {
                throw new IllegalStateException("权限 " + permission.getPermCode()
                        + " 的父节点 " + permission.getParentId() + " 不存在");
            }
            // 安全式的 add 不在接口上，这里必须转型。这段代码就是“安全式代价”的样本：
            // 建树的人知道手里拿的是组（刚 new 出来的），但仍然要向编译器证明一次
            ((PermissionGroupSafe) parent).add(node);
        }

        if (roots.size() == 1) {
            return roots.get(0);
        }
        PermissionGroupSafe virtualRoot = new PermissionGroupSafe("root", "系统权限根节点");
        for (PermissionComponentSafe root : roots) {
            virtualRoot.add(root);
        }
        return virtualRoot;
    }

    /** 收集所有被当作父节点的 id。出现在这个集合里，说明它有孩子，应该建成组。 */
    private static Set<Long> collectParentIds(List<Permission> all) {
        Set<Long> parentIds = new HashSet<>();
        for (Permission permission : all) {
            if (permission.getParentId() != null) {
                parentIds.add(permission.getParentId());
            }
        }
        return parentIds;
    }
}

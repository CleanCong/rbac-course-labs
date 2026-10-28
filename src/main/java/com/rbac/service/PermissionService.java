package com.rbac.service;

import com.rbac.model.Permission;
import com.rbac.pattern.composite.PermissionComponent;

import java.util.List;

/**
 * 权限业务接口。
 *
 * 除了权限本身的增删改查，还负责把平铺的权限数据组织成树，并在树上做校验。
 * 返回类型用的是 PermissionComponent 接口而不是具体实现，
 * 上层因此不需要知道节点到底是单个权限还是一组权限。
 */
public interface PermissionService {

    /**
     * 新建权限。
     *
     * 会校验权限码与 resource、action 三者一致（user:add 必须对应 user 与 add），
     * 不一致抛 BusinessException。这条规则放在业务层而不是数据库，
     * 是因为它约束的是“这三个字段之间的语义”，不是某一列的取值范围。
     */
    Permission createPermission(Permission permission);

    /** 修改权限的显示名称。权限码与它的两个维度不参与修改。 */
    Permission updatePermission(Permission permission);

    /** 删除权限。已被角色引用的记录随外键级联删除，删除前会确认权限存在。 */
    void deletePermission(Long permissionId);

    /** 按主键查询，不存在抛 BusinessException。 */
    Permission findById(Long permissionId);

    /**
     * 按权限码查询，不存在返回 null。
     *
     * 与 findById 的口径不同：主键查不到通常意味着数据被删了，属于异常；
     * 权限码查不到往往是在判断“这个码能不能用”，返回 null 比抛异常更好用。
     */
    Permission findByPermCode(String permCode);

    /** 查询全部权限，按主键升序。 */
    List<Permission> findAll();

    /**
     * 构建完整的权限树。
     *
     * 容器节点取自 resource 列，叶子节点是每条具体权限，根节点是一个名为 root 的虚拟节点。
     * 每次调用都重新从库里读，不在服务里缓存：权限变更后如果忘了清缓存，
     * 校验结果会与数据库不一致，而这类错误极难排查。
     */
    PermissionComponent buildPermissionTree();

    /**
     * 在给定树上校验某个权限码是否存在。
     *
     * 注意这个方法回答的是“权限体系里有这个码吗”，不是“某个用户有这个权限”。
     * 用户维度的判断要用 UserService.getUserPermissionCodes。
     */
    boolean checkPermission(String permCode, PermissionComponent root);
}

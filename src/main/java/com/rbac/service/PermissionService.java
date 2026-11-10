package com.rbac.service;

import com.rbac.model.Permission;
import com.rbac.pattern.composite.PermissionComponent;
import com.rbac.pattern.composite.PermissionComponentSafe;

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
     * 构建完整的权限树（透明式）。
     *
     * 容器节点与叶子节点来自同一张表，父子关系读 parent_id。
     * 每次调用都重新从库里读，不在服务里缓存：权限变更后如果忘了清缓存，
     * 校验结果会与数据库不一致，而这类错误极难排查。
     */
    PermissionComponent buildPermissionTree();

    /**
     * 构建安全式的权限树，数据与结构与上面那棵完全相同。
     *
     * 单独一个方法而不是加个参数，是因为两者的返回类型没有公共父类型：
     * 透明式和安全式本来就是两套接口，硬用一个方法返回 Object 会丢掉类型信息。
     * 这个方法只给演示和对比用，业务代码走透明式那一棵。
     */
    PermissionComponentSafe buildPermissionTreeSafe();

    /**
     * 在给定树上校验某个权限码是否存在。
     *
     * 注意这个方法回答的是“权限体系里有这个码吗”，不是“某个用户有这个权限”。
     * 用户维度的判断要用 UserService.getUserPermissionCodes。
     */
    boolean checkPermission(String permCode, PermissionComponent root);

    /**
     * 校验一条完整权限路径，如 system:user:add。
     *
     * 与 checkPermission 的区别在于它要求链路上每一级都在：只判断终点存在的话，
     * 一个父节点被删掉的孤儿节点仍然会被认作有效，而那条路径实际上是断的。
     *
     * 路径从根开始写，段与段之间用冒号。组节点占一段，用它的标识（system、user）；
     * 叶子节点占一段，用动作名（add）。所以 user:add 这条权限的完整路径是
     * system:user:add，而不是 system:user:user:add。
     *
     * 终点可以是组也可以是叶子：组本身也是可授予的权限，走到那里就算有效。
     */
    boolean checkPath(String path, PermissionComponent root);

    /**
     * 沿路径走一遍，返回终点节点；走不到返回 null。
     *
     * checkPath 只回答"通不通"，这个方法回答"走到哪"。判断某个用户有没有某条路径的权限时，
     * 需要先拿到终点节点，才知道该比对哪个权限码。
     */
    PermissionComponent findByPath(String path, PermissionComponent root);

    /**
     * 把权限节点移到另一个父节点下面。newParentId 传 null 表示提升为根节点。
     *
     * 移动前检查三件事：节点存在、目标父节点存在且是组、目标不是自己的子孙。
     * 第三条是环检测——父子关系一旦成环，路径回推永远走不到头，会直接把线程挂死。
     *
     * 移动只改结构，不改权限码。权限码是业务标识，被角色授权和代码引用，它该稳定；
     * 路径是结构信息，结构变了路径跟着变就好。
     */
    Permission movePermission(Long permissionId, Long newParentId);
}

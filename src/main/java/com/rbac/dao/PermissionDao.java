package com.rbac.dao;

import com.rbac.model.Permission;

import java.util.List;

/**
 * 权限数据访问接口。
 *
 * 权限是 RBAC 的叶子节点，不再往下挂别的东西，因此这一层的方法最少。
 * 其中 findUnassigned 值得单独说明：它回答的是“哪些权限还没分配给任何角色”，
 * 这属于管理界面上的常用视图，实现时只能用外连接，用内连接会把这种合法状态直接过滤掉。
 */
public interface PermissionDao {

    /** 按主键查询，不存在返回 null。 */
    Permission findById(long id);

    /** 按权限码查询，不存在返回 null。权限判定就是拿它做等值查询。 */
    Permission findByPermCode(String permCode);

    /** 查询全部权限，无数据返回空列表。 */
    List<Permission> findAll();

    /** 按资源类型查询，无数据返回空列表。用于“用户模块一共有哪些权限”这类界面。 */
    List<Permission> findByResource(String resource);

    /** 查询尚未分配给任何角色的权限。 */
    List<Permission> findUnassigned();

    /** 插入权限，返回生成的主键。 */
    long insert(Permission permission);

    /**
     * 按主键更新，返回是否至少更新一行。
     *
     * 只更新显示名称。权限码与它的两个维度一旦生成就不再修改，
     * 否则代码里引用的权限标识会与实际数据对不上，而且这种错误很难发现。
     */
    boolean update(Permission permission);

    /**
     * 只更新父节点，返回是否命中记录。
     *
     * 单独一个方法而不是并进 update：父子关系是树的结构，改名是显示信息，
     * 两件事混在一起时，一次“只改名字”的调用如果把 parentId 传成 null，
     * 就会把这个节点连同它的子树从树上摘下来，而且不会有任何报错。
     */
    boolean updateParent(long id, Long parentId);

    /** 按主键删除，返回是否真的删除了行。已分配给角色的记录随外键级联删除。 */
    boolean deleteById(long id);
}

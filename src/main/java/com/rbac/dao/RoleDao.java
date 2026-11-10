package com.rbac.dao;

import com.rbac.model.Permission;
import com.rbac.model.PermissionGrant;
import com.rbac.model.Role;

import java.util.List;

/**
 * 角色数据访问接口。
 *
 * 角色是权限的集合，所以这一层最典型的两类操作是“管角色本身”和“管角色与权限的绑定”。
 * 约束与 UserDao 相同：不出现 JDBC 类型，不出现方言方法，错误统一为上层的持久化异常。
 */
public interface RoleDao {

    /** 按主键查询，不存在返回 null。 */
    Role findById(long id);

    /** 按角色名查询，不存在返回 null。角色名唯一，常用于判断角色是否已存在。 */
    Role findByRoleName(String roleName);

    /** 查询全部角色，无数据返回空列表。 */
    List<Role> findAll();

    /** 按关键字分页查询，同时匹配角色名与说明。offset 由业务层按页码换算，DAO 不认识页码。 */
    List<Role> findByCondition(String keyword, int offset, int limit);

    /** 统计符合关键字的角色总数，与 findByCondition 共用过滤条件。 */
    long countByCondition(String keyword);

    /** 插入角色，返回生成的主键。 */
    long insert(Role role);

    /** 按主键更新，返回是否至少更新一行。改名撞上唯一约束会抛唯一冲突。 */
    boolean update(Role role);

    /** 按主键删除，返回是否真的删除了行。该角色的授权与用户绑定随外键级联删除。 */
    boolean deleteById(long id);

    /** 授予权限；重复授权返回 false，不抛异常。理由同 UserDao.assignRole。 */
    boolean assignPermission(long roleId, long permissionId);

    /**
     * 写一条授权记录，并指定它是授予还是明确拒绝。
     *
     * 同一对 (角色, 权限) 已存在时覆盖原有的状态，不抛重复键：
     * "把这个权限从授予改成拒绝"是一次正当操作，不该让调用方先删再插。
     */
    boolean assignPermission(long roleId, long permissionId, boolean denied);

    /** 撤销权限，返回是否真的删除了关联行。 */
    boolean revokePermission(long roleId, long permissionId);

    /**
     * 清空该角色的全部权限绑定，返回删除的行数。
     *
     * 与 UserDao.deleteRolesByUserId 同理：重新分配是整体替换，
     * 必须先清后插，两件事在同一事务里完成才具备原子性。
     */
    int deletePermissionsByRoleId(long roleId);

    /** 只改状态，不动角色名与说明。单独一个方法是为了避免为了禁用而先查一遍再整行更新。 */
    boolean updateStatus(long roleId, int status);

    /** 查询角色拥有的全部权限，无数据返回空列表。只返回权限本身，不带授予还是拒绝的状态。 */
    List<Permission> findPermissionsByRoleId(long roleId);

    /**
     * 查询角色的全部授权记录，带授予/拒绝状态。
     *
     * 与上面那个方法的区别在于它能区分"没给"和"明确不给"：
     * 前者只是没有记录，后者是一条 effect = DENY 的记录，权限计算时要把这一支剔掉。
     */
    List<PermissionGrant> findGrantsByRoleId(long roleId);
}

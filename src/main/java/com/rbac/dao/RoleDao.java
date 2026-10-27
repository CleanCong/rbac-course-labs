package com.rbac.dao;

import com.rbac.model.Permission;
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

    /** 插入角色，返回生成的主键。 */
    long insert(Role role);

    /** 按主键更新，返回是否至少更新一行。改名撞上唯一约束会抛唯一冲突。 */
    boolean update(Role role);

    /** 按主键删除，返回是否真的删除了行。该角色的授权与用户绑定随外键级联删除。 */
    boolean deleteById(long id);

    /** 授予权限；重复授权返回 false，不抛异常。理由同 UserDao.assignRole。 */
    boolean assignPermission(long roleId, long permissionId);

    /** 撤销权限，返回是否真的删除了关联行。 */
    boolean revokePermission(long roleId, long permissionId);

    /** 查询角色拥有的全部权限，无数据返回空列表。 */
    List<Permission> findPermissionsByRoleId(long roleId);
}

package com.rbac.service;

import com.rbac.model.Permission;
import com.rbac.model.Role;

import java.util.List;

/**
 * 角色业务接口。
 *
 * 角色是用户与权限之间的中间层，所以这里有两类操作：管角色本身（增删改查、状态），
 * 以及管角色与权限的绑定。分配动作只认“角色 → 权限”这个方向，
 * “用户 → 角色”在 UserService 里，两边不交叉。
 */
public interface RoleService {

    /** 新建角色。角色名重复抛 BusinessException，返回带主键的实体。 */
    Role createRole(Role role);

    /** 修改角色名、说明与状态。角色不存在抛 RoleNotFoundException。 */
    Role updateRole(Role role);

    /** 删除角色。该角色上的授权与用户绑定随外键级联删除，删除前会确认角色存在。 */
    void deleteRole(Long roleId);

    /** 按主键查询，不存在抛 RoleNotFoundException。 */
    Role findById(Long roleId);

    /**
     * 按角色名查询，不存在返回 null。
     *
     * 这一个返回 null 而不抛异常，因为它常被用来做“这个名字可用吗”的判断，
     * 抛异常会逼调用方用 try-catch 表达一个正常的分支。
     */
    Role findByRoleName(String roleName);

    /** 查询全部角色，按主键升序。数据量小时用于下拉框与权限树展示。 */
    List<Role> findAll();

    /** 按关键字分页查询，同时匹配角色名与说明。页码从 1 开始。 */
    List<Role> findRolesByCondition(String keyword, int page, int size);

    /** 统计总数，与分页查询配套。 */
    long countRolesByCondition(String keyword);

    /** 禁用角色。角色仍留在用户身上，但不再贡献权限。幂等。 */
    void disableRole(Long roleId);

    /** 启用角色。与 disableRole 对称，同样幂等。 */
    void enableRole(Long roleId);

    /**
     * 重新分配角色的权限：整体替换，不是增量追加。
     *
     * 传空列表表示收回全部权限。先清空再逐条插入，整个过程在同一事务里，
     * 中途失败会整体回滚，不会出现“权限被清空了但新的没写上”这种最坏结果。
     *
     * 这个重载只表达“授予”，所有条目都写成 GRANT，对应界面上把节点全部勾选的情况。
     */
    void assignPermissionsToRole(Long roleId, List<Long> permissionIds);

    /**
     * 重新分配角色的权限，同时表达授予和明确拒绝。
     *
     * 对应界面上那棵三态的权限树：勾选的进 grantedIds，明确取消的进 deniedIds，
     * 没碰过的两者都不进（跟随继承）。两个列表里的主键不能重复，
     * 同一条权限既授予又拒绝本身是矛盾的，会在入口被判为参数错误。
     *
     * 整体替换的语义与上面一致：先清空这个角色的全部授权记录，再按两个列表分别写入。
     *
     * 拒绝优先于任何来源的授予。如果这个角色拒绝了一条权限，用户即使通过别的角色拿到了它，
     * 最终结果里也没有——这是有意的，否则多加一个角色就能把禁止绕过去。
     */
    void assignPermissionsToRole(Long roleId, List<Long> grantedIds, List<Long> deniedIds);

    /** 查角色当前拥有的权限，按主键升序。 */
    List<Permission> getRolePermissions(Long roleId);
}

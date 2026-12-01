package com.rbac.security.secured;

import com.rbac.model.Permission;
import com.rbac.model.Role;
import com.rbac.security.PermissionCodes;
import com.rbac.security.annotation.RequiresPermission;
import com.rbac.service.RoleService;

import java.util.List;

/**
 * 带权限声明的角色服务接口。
 *
 * 与 SecuredUserService 同理：继承原接口、只加注解，实验三的 RoleService 不动。
 */
public interface SecuredRoleService extends RoleService {

    /** 新增角色需要 role:add。 */
    @Override
    @RequiresPermission(PermissionCodes.ROLE_ADD)
    Role createRole(Role role);

    /** 修改角色需要 role:update。 */
    @Override
    @RequiresPermission(PermissionCodes.ROLE_UPDATE)
    Role updateRole(Role role);

    /** 删除角色需要 role:delete。 */
    @Override
    @RequiresPermission(PermissionCodes.ROLE_DELETE)
    void deleteRole(Long roleId);

    /** 查看角色需要 role:read。 */
    @Override
    @RequiresPermission(PermissionCodes.ROLE_READ)
    Role findById(Long roleId);

    /** 按名查看角色需要 role:read。 */
    @Override
    @RequiresPermission(PermissionCodes.ROLE_READ)
    Role findByRoleName(String roleName);

    /** 查询全部角色需要 role:read。 */
    @Override
    @RequiresPermission(PermissionCodes.ROLE_READ)
    List<Role> findAll();

    /** 分页查询角色需要 role:read。 */
    @Override
    @RequiresPermission(PermissionCodes.ROLE_READ)
    List<Role> findRolesByCondition(String keyword, int page, int size);

    /** 统计角色数需要 role:read。 */
    @Override
    @RequiresPermission(PermissionCodes.ROLE_READ)
    long countRolesByCondition(String keyword);

    /** 禁用角色属于修改操作。 */
    @Override
    @RequiresPermission(PermissionCodes.ROLE_UPDATE)
    void disableRole(Long roleId);

    /** 启用角色属于修改操作。 */
    @Override
    @RequiresPermission(PermissionCodes.ROLE_UPDATE)
    void enableRole(Long roleId);

    /** 分配角色权限需要 role:assign。 */
    @Override
    @RequiresPermission(PermissionCodes.ROLE_ASSIGN)
    void assignPermissionsToRole(Long roleId, List<Long> permissionIds);

    /** 带拒绝的分配同样需要 role:assign。 */
    @Override
    @RequiresPermission(PermissionCodes.ROLE_ASSIGN)
    void assignPermissionsToRole(Long roleId, List<Long> grantedIds, List<Long> deniedIds);

    /** 查看角色权限需要 role:read。 */
    @Override
    @RequiresPermission(PermissionCodes.ROLE_READ)
    List<Permission> getRolePermissions(Long roleId);
}

package com.rbac.security.proxy;

import com.rbac.model.Permission;
import com.rbac.model.Role;
import com.rbac.service.RoleService;

import java.util.List;

/**
 * 角色服务的静态保护代理。
 *
 * 与用户代理同构：实现原接口、构造器接收真实对象、每个方法先校验再委托。
 * 两个 assignPermissionsToRole 重载都映射到 role:assign。
 */
public final class RolePermissionCheckProxy implements RoleService {

    /** 真实角色服务。 */
    private final RoleService target;

    /** 权限校验与审计发布。 */
    private final PermissionCheckSupport support;

    /** 注入真实对象与校验支持。 */
    public RolePermissionCheckProxy(RoleService target, PermissionCheckSupport support) {
        this.target = target;
        this.support = support;
    }

    /** 新增角色需要 role:add。 */
    @Override
    public Role createRole(Role role) {
        support.check("RoleService", "createRole");
        return target.createRole(role);
    }

    /** 修改角色需要 role:update。 */
    @Override
    public Role updateRole(Role role) {
        support.check("RoleService", "updateRole");
        return target.updateRole(role);
    }

    /** 删除角色需要 role:delete。 */
    @Override
    public void deleteRole(Long roleId) {
        support.check("RoleService", "deleteRole");
        target.deleteRole(roleId);
    }

    /** 查看角色需要 role:read。 */
    @Override
    public Role findById(Long roleId) {
        support.check("RoleService", "findById");
        return target.findById(roleId);
    }

    /** 按名查看角色需要 role:read。 */
    @Override
    public Role findByRoleName(String roleName) {
        support.check("RoleService", "findByRoleName");
        return target.findByRoleName(roleName);
    }

    /** 查询全部角色需要 role:read。 */
    @Override
    public List<Role> findAll() {
        support.check("RoleService", "findAll");
        return target.findAll();
    }

    /** 分页查询需要 role:read。 */
    @Override
    public List<Role> findRolesByCondition(String keyword, int page, int size) {
        support.check("RoleService", "findRolesByCondition");
        return target.findRolesByCondition(keyword, page, size);
    }

    /** 统计角色数需要 role:read。 */
    @Override
    public long countRolesByCondition(String keyword) {
        support.check("RoleService", "countRolesByCondition");
        return target.countRolesByCondition(keyword);
    }

    /** 禁用角色需要 role:update。 */
    @Override
    public void disableRole(Long roleId) {
        support.check("RoleService", "disableRole");
        target.disableRole(roleId);
    }

    /** 启用角色需要 role:update。 */
    @Override
    public void enableRole(Long roleId) {
        support.check("RoleService", "enableRole");
        target.enableRole(roleId);
    }

    /** 分配权限需要 role:assign。 */
    @Override
    public void assignPermissionsToRole(Long roleId, List<Long> permissionIds) {
        support.check("RoleService", "assignPermissionsToRole");
        target.assignPermissionsToRole(roleId, permissionIds);
    }

    /** 带拒绝的分配同样需要 role:assign。 */
    @Override
    public void assignPermissionsToRole(Long roleId, List<Long> grantedIds, List<Long> deniedIds) {
        support.check("RoleService", "assignPermissionsToRole");
        target.assignPermissionsToRole(roleId, grantedIds, deniedIds);
    }

    /** 查看角色权限需要 role:read。 */
    @Override
    public List<Permission> getRolePermissions(Long roleId) {
        support.check("RoleService", "getRolePermissions");
        return target.getRolePermissions(roleId);
    }
}

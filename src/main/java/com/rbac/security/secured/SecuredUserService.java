package com.rbac.security.secured;

import com.rbac.model.Role;
import com.rbac.model.User;
import com.rbac.security.PermissionCodes;
import com.rbac.security.annotation.RequiresPermission;
import com.rbac.service.UserService;

import java.util.List;
import java.util.Set;

/**
 * 带权限声明的用户服务接口。
 *
 * 继承 UserService，只重声明方法并加注解，不改变任何方法签名。
 * 这样实验三的 UserService 一行不用改，动态代理又能从接口方法上读到注解。
 *
 * 所有方法都重声明，而不是只写需要校验的几个：login 也要显式出现，
 * 表示“它是公开方法”，而不是“忘了配”。PermissionMapping 的完整性测试会遍历这里。
 */
public interface SecuredUserService extends UserService {

    /** 新增用户需要 user:add。 */
    @Override
    @RequiresPermission(PermissionCodes.USER_ADD)
    User register(User user);

    /** 登录是公开方法，不要求任何权限；用户还没有身份，不可能先鉴权再登录。 */
    @Override
    User login(String username, String password);

    /** 修改用户需要 user:update。 */
    @Override
    @RequiresPermission(PermissionCodes.USER_UPDATE)
    User updateUser(User user);

    /** 禁用用户属于修改操作。 */
    @Override
    @RequiresPermission(PermissionCodes.USER_UPDATE)
    void disableUser(Long userId);

    /** 启用用户属于修改操作。 */
    @Override
    @RequiresPermission(PermissionCodes.USER_UPDATE)
    void enableUser(Long userId);

    /** 删除用户需要 user:delete。 */
    @Override
    @RequiresPermission(PermissionCodes.USER_DELETE)
    void deleteUser(Long userId);

    /** 查看用户需要 user:read。 */
    @Override
    @RequiresPermission(PermissionCodes.USER_READ)
    User findById(Long userId);

    /** 分页查询用户需要 user:read。 */
    @Override
    @RequiresPermission(PermissionCodes.USER_READ)
    List<User> findUsersByCondition(String keyword, int page, int size);

    /** 统计用户数需要 user:read。 */
    @Override
    @RequiresPermission(PermissionCodes.USER_READ)
    long countUsersByCondition(String keyword);

    /** 分配用户角色，本项目归到 perm:assign（权限管理里的“分配用户角色”）。 */
    @Override
    @RequiresPermission(PermissionCodes.PERM_ASSIGN)
    void assignRolesToUser(Long userId, List<Long> roleIds);

    /** 查看用户角色需要 user:read。 */
    @Override
    @RequiresPermission(PermissionCodes.USER_READ)
    List<Role> getUserRoles(Long userId);

    /** 计算用户权限需要 user:read。 */
    @Override
    @RequiresPermission(PermissionCodes.USER_READ)
    Set<String> getUserPermissionCodes(Long userId);

    /** 路径校验需要 user:read。 */
    @Override
    @RequiresPermission(PermissionCodes.USER_READ)
    boolean hasPermission(Long userId, String path);
}

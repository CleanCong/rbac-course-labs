package com.rbac.security.proxy;

import com.rbac.model.Role;
import com.rbac.model.User;
import com.rbac.service.UserService;

import java.util.List;
import java.util.Set;

/**
 * 用户服务的静态保护代理。
 *
 * 实现与真实对象相同的 UserService 接口，构造器接收真实对象和校验支持，
 * 每个方法只做两件事：先校验权限，再委托。没有业务逻辑，也不自己创建 DAO。
 */
public final class UserPermissionCheckProxy implements UserService {

    /** 真实用户服务。 */
    private final UserService target;

    /** 权限校验与审计发布。 */
    private final PermissionCheckSupport support;

    /** 注入真实对象与校验支持。 */
    public UserPermissionCheckProxy(UserService target, PermissionCheckSupport support) {
        this.target = target;
        this.support = support;
    }

    /** 新增用户需要 user:add。 */
    @Override
    public User register(User user) {
        support.check("UserService", "register");
        return target.register(user);
    }

    /** 登录是公开方法，support 会直接放行。 */
    @Override
    public User login(String username, String password) {
        support.check("UserService", "login");
        return target.login(username, password);
    }

    /** 修改用户需要 user:update。 */
    @Override
    public User updateUser(User user) {
        support.check("UserService", "updateUser");
        return target.updateUser(user);
    }

    /** 禁用用户需要 user:update。 */
    @Override
    public void disableUser(Long userId) {
        support.check("UserService", "disableUser");
        target.disableUser(userId);
    }

    /** 启用用户需要 user:update。 */
    @Override
    public void enableUser(Long userId) {
        support.check("UserService", "enableUser");
        target.enableUser(userId);
    }

    @Override
    public void deleteUser(Long userId) {
        support.check("UserService", "deleteUser");
        target.deleteUser(userId);
    }

    /** 查看用户需要 user:read。 */
    @Override
    public User findById(Long userId) {
        support.check("UserService", "findById");
        return target.findById(userId);
    }

    /** 分页查询需要 user:read。 */
    @Override
    public List<User> findUsersByCondition(String keyword, int page, int size) {
        support.check("UserService", "findUsersByCondition");
        return target.findUsersByCondition(keyword, page, size);
    }

    /** 统计用户数需要 user:read。 */
    @Override
    public long countUsersByCondition(String keyword) {
        support.check("UserService", "countUsersByCondition");
        return target.countUsersByCondition(keyword);
    }

    /** 分配用户角色需要 perm:assign。 */
    @Override
    public void assignRolesToUser(Long userId, List<Long> roleIds) {
        support.check("UserService", "assignRolesToUser");
        target.assignRolesToUser(userId, roleIds);
    }

    /** 查看用户角色需要 user:read。 */
    @Override
    public List<Role> getUserRoles(Long userId) {
        support.check("UserService", "getUserRoles");
        return target.getUserRoles(userId);
    }

    /** 计算用户权限需要 user:read。 */
    @Override
    public Set<String> getUserPermissionCodes(Long userId) {
        support.check("UserService", "getUserPermissionCodes");
        return target.getUserPermissionCodes(userId);
    }

    /** 路径校验需要 user:read。 */
    @Override
    public boolean hasPermission(Long userId, String path) {
        support.check("UserService", "hasPermission");
        return target.hasPermission(userId, path);
    }
}

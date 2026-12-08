package com.rbac.service;

import com.rbac.model.Role;
import com.rbac.model.User;

import java.util.List;
import java.util.Set;

/**
 * 用户业务接口。
 *
 * 只处理“人”这一侧的事情：注册登录、资料与状态、按条件查找、以及把角色挂到人身上。
 * 角色本身怎么增删改属于 RoleService，用户最终拥有哪些权限要经过角色再经过权限树，
 * 这部分计算放在这里，因为对外的语义是“这个人能做什么”。
 */
public interface UserService {

    /**
     * 注册用户。
     *
     * 传入的实体用 {@link User#forRegistration} 构造，第二个参数是明文口令；
     * 方法内部完成参数校验、重名检查、口令加密与默认状态设置，返回带主键的实体。
     * 用户名或邮箱重复抛 BusinessException，不返回 null 让调用方去猜。
     */
    User register(User user);

    /** 登录认证。用户不存在抛 UserNotFoundException，被禁用或密码错误抛 BusinessException。 */
    User login(String username, String password);

    /**
     * 修改用户资料。
     *
     * 允许改登录名、邮箱与状态；没给新口令时保留原哈希，给了才重新加密。
     * 主键对应的用户不存在抛 UserNotFoundException。
     */
    User updateUser(User user);

    /** 禁用用户。幂等：已经是禁用状态时直接返回，不报错。 */
    void disableUser(Long userId);

    /** 启用用户。与 disableUser 对称，同样幂等。 */
    void enableUser(Long userId);

    /** 删除用户。用户角色关系由外键级联删除。 */
    void deleteUser(Long userId);

    /** 按主键查询。不存在抛 UserNotFoundException，不返回 null。 */
    User findById(Long userId);

    /**
     * 按关键字分页查询，关键字同时匹配登录名与邮箱。
     *
     * 页码从 1 开始；分页参数不合法抛 BusinessException。
     * 返回的是当前页的数据，总数需要另行调用 countUsersByCondition。
     */
    List<User> findUsersByCondition(String keyword, int page, int size);

    /** 统计符合关键字的用户总数，与分页查询配套，用于算总页数。 */
    long countUsersByCondition(String keyword);

    /**
     * 重新分配用户的角色：整体替换，不是增量追加。
     *
     * 传空列表表示收回全部角色。整个“先清空、再写入”放在同一事务里，
     * 中途失败不会留下一个没有角色的用户。
     */
    void assignRolesToUser(Long userId, List<Long> roleIds);

    /** 查用户当前挂着的角色，包含已被禁用的角色（界面上要能看到它们的存在）。 */
    List<Role> getUserRoles(Long userId);

    /**
     * 计算用户最终拥有的全部权限码。
     *
     * 路径是“用户 → 角色 → 权限”，只统计启用状态的角色；
     * 结果里包含权限继承带来的父节点标识，例如拥有 user:add 时也会得到 user。
     */
    Set<String> getUserPermissionCodes(Long userId);

    /**
     * 判断用户是否具有某条权限路径，如 system:user:add。
     *
     * 这是"路径验证"和"用户权限"两件事的合取：路径本身要在权限树里成立，
     * 用户也确实拥有终点那一条。两个条件缺一不可，只查其中一个都会给出错误答案。
     *
     * 继承和覆盖会自动生效，因为用户权限集合本身就是按这两条规则算出来的：
     * 授予了 system 组的用户，路径能走到叶子；被明确拒绝的那一条不在集合里。
     */
    boolean hasPermission(Long userId, String path);
}

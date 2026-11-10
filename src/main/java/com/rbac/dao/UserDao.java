package com.rbac.dao;

import com.rbac.model.PermissionGrant;
import com.rbac.model.Role;
import com.rbac.model.User;

import java.util.List;

/**
 * 用户数据访问接口。
 *
 * 这里出现的每个方法都对应一句业务话，而不是一条 SQL。
 * 接口里不出现 JDBC 类型、不出现方言方法，数据库错误统一包装为 PersistenceException，
 * 因此上层的代码换一个数据库时完全不需要修改。
 *
 * 与角色相关的方法放在这里而不是放在 RoleDao：赋权的入口在用户管理界面，主语是用户。
 * 这条线不划清，后面容易出现两边都写一份或者两边都不写的情况。
 */
public interface UserDao {

    /** 按主键查询，不存在返回 null。 */
    User findById(long id);

    /** 按登录名查询，不存在返回 null。登录与重名检查都依赖这个方法。 */
    User findByUsername(String username);

    /** 查询全部用户，无数据返回空列表。 */
    List<User> findAll();

    /**
     * 按关键字分页查询。keyword 为空表示不过滤，否则同时匹配登录名与邮箱。
     *
     * offset 与 limit 由业务层按页码换算后传入，DAO 不认识“第几页”这种概念：
     * 页码越界该报错还是返回空页，属于业务规则，不该由数据访问层决定。
     */
    List<User> findByCondition(String keyword, int offset, int limit);

    /** 统计符合关键字的用户总数，与 findByCondition 用同一套过滤条件，供分页计算总页数。 */
    long countByCondition(String keyword);

    /** 插入用户，返回生成的主键。创建时间与主键都会回填到传入的实体上。 */
    long insert(User user);

    /**
     * 按主键更新，返回是否至少更新一行。
     *
     * 返回 false 表示主键对应的记录不存在，而不是“值没变化”，
     * 因为数据库无法区分“更新了但值相同”和“没有匹配到行”之外的情况。
     */
    boolean update(User user);

    /** 按主键删除，返回是否真的删除了行。该用户的角色绑定随外键级联删除。 */
    boolean deleteById(long id);

    /**
     * 授予角色；重复授权返回 false，不抛异常。
     *
     * 这条界线是按“你要求的事是否已经成立”划的：已经授过说明目标状态达成了，不算失败；
     * 而用户或角色不存在说明这件事根本做不了，会抛出外键异常。
     */
    boolean assignRole(long userId, long roleId);

    /** 撤销角色，返回是否真的删除了关联行。 */
    boolean revokeRole(long userId, long roleId);

    /**
     * 清空该用户的全部角色绑定，返回删除的行数。
     *
     * “重新分配”的语义是把角色集合整体替换掉，逐个撤销需要先查出旧集合，
     * 一次删除既少一次往返，也避免查与删之间集合发生变化。
     * 这个方法与后面的批量授予必须处在同一事务里，否则中途失败会留下一个没有角色的用户。
     */
    int deleteRolesByUserId(long userId);

    /** 查询用户的全部角色，无数据返回空列表。 */
    List<Role> findRolesByUserId(long userId);

    /**
     * 查询用户通过角色获得的全部权限码，已去重。
     *
     * 一个用户可能有多个角色，权限会重叠，去重由 SQL 的 DISTINCT 完成，
     * 这样上层拿到的是一份干净的结果，不必自己处理重复。
     */
    List<String> findPermissionCodesByUserId(long userId);

    /**
     * 查询用户的全部授权记录，带授予/拒绝状态和完整权限字段。
     *
     * 与上面那个方法的区别有两处：返回的是实体而不是码，因为权限继承要往下展开子树，
     * 需要知道每条记录是组还是叶子、父节点是谁；返回的还带一个状态，
     * 因为"明确拒绝"和"没有授予"在权限计算里是两回事。
     *
     * 同一权限可能被不同角色分别授予和拒绝，这时会返回两条，由上层按拒绝优先处理。
     * 禁用的角色不参与：它的授权不该再生效，这一点放在 SQL 里过滤比在上层判更可靠。
     */
    List<PermissionGrant> findPermissionGrants(long userId);
}

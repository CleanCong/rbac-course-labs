package com.rbac.factory;

import com.rbac.dao.AuditLogDao;
import com.rbac.dao.PermissionDao;
import com.rbac.dao.RoleDao;
import com.rbac.dao.UserDao;

/**
 * 抽象工厂：创建同一数据库族的四个 DAO。
 *
 * 这一层只声明“能造什么”，不声明“怎么连库”。连接串、账号、池参数都不允许出现在这里，
 * 因为它们是配置，不是产品契约；一旦写进来，工厂接口就与具体环境绑死，
 * 上层每换一个库都要跟着改。
 *
 * 四个 create 方法构成一个产品族，它们必须来自同一个数据库：
 * 如果 UserDao 用 MySQL、AuditLogDao 用 SQLite，联表查询立刻失效。
 * 这条约束在本实现里是结构保证——具体工厂在构造时就绑定了本族的数据源。
 */
public interface DaoFactory {

    /** 创建本族的用户 DAO。 */
    UserDao createUserDao();

    /** 创建本族的角色 DAO。 */
    RoleDao createRoleDao();

    /** 创建本族的权限 DAO。 */
    PermissionDao createPermissionDao();

    /**
     * 创建本族的审计日志 DAO。
     *
     * 实验四新增。审计表没有外键，也不参与联表，但它仍然属于"同一个库"的产品族：
     * 审计日志必须和业务数据落在同一个数据库里，否则"业务提交了、审计还没到"
     * 会变成跨库一致性问题。
     */
    AuditLogDao createAuditLogDao();

    /**
     * 产品族标识，如 mysql、sqlite。
     *
     * 由工厂自己报告，而不是由外部传入，这样装配层不需要维护一张
     * “族名对应哪个类”的映射表，注册表的 key 也就永远和实现一致。
     */
    String getProductFamily();
}

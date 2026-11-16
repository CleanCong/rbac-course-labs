package com.rbac.factory;

import com.rbac.dao.AuditLogDao;
import com.rbac.dao.PermissionDao;
import com.rbac.dao.RoleDao;
import com.rbac.dao.UserDao;
import com.rbac.dao.impl.mysql.MysqlAuditLogDao;
import com.rbac.dao.impl.mysql.MysqlPermissionDao;
import com.rbac.dao.impl.mysql.MysqlRoleDao;
import com.rbac.dao.impl.mysql.MysqlUserDao;

import javax.sql.DataSource;

/**
 * MySQL 产品族的具体工厂。
 *
 * 构造时注入该族的数据源，因此四个 create 出来的 DAO 必然共用同一个连接池——
 * 这一点是结构保证，不依赖调用方自觉。工厂只持有一个 DataSource，不持有连接串与池参数。
 *
 * 每多一个数据库，就多一个这样的类，已有类一行都不用改，这就是开闭原则在本实验里的落地方式。
 */
public final class MysqlDaoFactory implements DaoFactory {

    /** 族名，与配置里的 db.mysql.* 以及注册表的 key 保持一致。 */
    public static final String FAMILY = "mysql";

    /** 本族的连接池，来自单例；工厂只知道它是 DataSource，不知道它是怎么建出来的。 */
    private final DataSource dataSource;

    /** 注入本族数据源，工厂自身不建连接、不持有连接串。 */
    public MysqlDaoFactory(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** 造出本族的用户 DAO，内部使用注入的数据源，不会另建连接。 */
    @Override
    public UserDao createUserDao() {
        return new MysqlUserDao(dataSource);
    }

    /** 造出本族的角色 DAO。 */
    @Override
    public RoleDao createRoleDao() {
        return new MysqlRoleDao(dataSource);
    }

    /** 造出本族的权限 DAO。 */
    @Override
    public PermissionDao createPermissionDao() {
        return new MysqlPermissionDao(dataSource);
    }

    /** 造出本族的审计日志 DAO。 */
    @Override
    public AuditLogDao createAuditLogDao() {
        return new MysqlAuditLogDao(dataSource);
    }

    /** 报告族名，供单例注册时作为 key。 */
    @Override
    public String getProductFamily() {
        return FAMILY;
    }
}

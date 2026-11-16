package com.rbac.factory;

import com.rbac.dao.AuditLogDao;
import com.rbac.dao.PermissionDao;
import com.rbac.dao.RoleDao;
import com.rbac.dao.UserDao;
import com.rbac.dao.impl.sqlite.SqliteAuditLogDao;
import com.rbac.dao.impl.sqlite.SqlitePermissionDao;
import com.rbac.dao.impl.sqlite.SqliteRoleDao;
import com.rbac.dao.impl.sqlite.SqliteUserDao;

import javax.sql.DataSource;

/**
 * SQLite 产品族的具体工厂。
 *
 * 新增一族时，这个类、对应的 DAO 包与初始化脚本都是新增文件，不改任何已有类：
 * 单例不认识它，接口也没为它改动过，装配层靠配置里的类名把它找出来。
 */
public final class SqliteDaoFactory implements DaoFactory {

    /** 族名，与配置里的 db.sqlite.* 以及注册表的 key 保持一致。 */
    public static final String FAMILY = "sqlite";

    /** 本族的连接池，由单例注入。 */
    private final DataSource dataSource;

    /** 注入本族数据源，工厂自身不建连接、不持有连接串。 */
    public SqliteDaoFactory(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /** 造出本族的用户 DAO。 */
    @Override
    public UserDao createUserDao() {
        return new SqliteUserDao(dataSource);
    }

    /** 造出本族的角色 DAO。 */
    @Override
    public RoleDao createRoleDao() {
        return new SqliteRoleDao(dataSource);
    }

    /** 造出本族的权限 DAO。 */
    @Override
    public PermissionDao createPermissionDao() {
        return new SqlitePermissionDao(dataSource);
    }

    /** 造出本族的审计日志 DAO。 */
    @Override
    public AuditLogDao createAuditLogDao() {
        return new SqliteAuditLogDao(dataSource);
    }

    /** 报告族名，供单例注册时作为 key。 */
    @Override
    public String getProductFamily() {
        return FAMILY;
    }
}

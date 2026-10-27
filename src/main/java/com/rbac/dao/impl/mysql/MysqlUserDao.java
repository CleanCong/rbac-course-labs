package com.rbac.dao.impl.mysql;

import com.rbac.dao.UserDao;
import com.rbac.dao.impl.RowMapper;
import com.rbac.exception.DuplicateKeyException;
import com.rbac.model.Role;
import com.rbac.model.User;
import com.rbac.model.UserStatus;

import javax.sql.DataSource;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

/**
 * MySQL 族的用户 DAO。
 *
 * 与 SQLite 族相比，除了行映射里时间列的读法不同，其余逻辑与 SQL 完全一致，
 * 这正是抽象工厂希望达到的效果：族与族之间的差异被压缩到最小的几处。
 */
public final class MysqlUserDao extends MysqlDaoSupport implements UserDao {

    /** 查询列清单集中定义，避免各条 SQL 的列顺序与行映射不一致。 */
    private static final String COLUMNS = "id, username, password_hash, email, status, create_time";

    /** 按主键查，走主键索引。 */
    private static final String SQL_FIND_BY_ID = "SELECT " + COLUMNS + " FROM users WHERE id = ?";
    /** 按登录名查，走 uk_users_username 唯一索引，登录与重名检查都靠它。 */
    private static final String SQL_FIND_BY_USERNAME = "SELECT " + COLUMNS + " FROM users WHERE username = ?";
    /** 全量查询，按主键排序保证两族输出顺序一致。 */
    private static final String SQL_FIND_ALL = "SELECT " + COLUMNS + " FROM users ORDER BY id";
    /** 插入用户。主键由自增列生成，创建时间由应用给值，不用数据库默认值。 */
    private static final String SQL_INSERT = "INSERT INTO users (username, password_hash, email, status, create_time)"
            + " VALUES (?, ?, ?, ?, ?)";
    /** 更新用户。id 放在最后作为条件，前面的参数顺序与实体字段一致，便于对照。 */
    private static final String SQL_UPDATE = "UPDATE users SET username = ?, password_hash = ?, email = ?, status = ?"
            + " WHERE id = ?";
    /** 删除用户。关联的角色记录由外键的级联删除处理，这里只删主表一行。 */
    private static final String SQL_DELETE = "DELETE FROM users WHERE id = ?";
    /** 授予角色。撞上复合主键的唯一约束说明已经授过，由调用方转成“无变化”。 */
    private static final String SQL_ASSIGN_ROLE = "INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)";
    /** 撤销角色。返回受影响行数为 0 表示本来就没有这条授权。 */
    private static final String SQL_REVOKE_ROLE = "DELETE FROM user_roles WHERE user_id = ? AND role_id = ?";
    /** 查用户拥有的角色，按 user_roles 走到 roles，用主键索引取用户侧。 */
    private static final String SQL_ROLES_OF_USER = "SELECT r.id, r.role_name, r.description, r.create_time"
            + " FROM roles r JOIN user_roles ur ON ur.role_id = r.id WHERE ur.user_id = ? ORDER BY r.id";
    /**
     * 查用户最终的权限码，跨四张表：users 的角色在 user_roles，角色的权限在 role_permissions，
     * 权限码在 permissions。一个用户可能同时拥有多个角色，权限会重叠，所以必须 DISTINCT 去重。
     */
    private static final String SQL_PERMISSION_CODES = "SELECT DISTINCT p.perm_code FROM permissions p"
            + " JOIN role_permissions rp ON rp.permission_id = p.id"
            + " JOIN user_roles ur ON ur.role_id = rp.role_id WHERE ur.user_id = ? ORDER BY p.perm_code";

    private static final RowMapper<User> USER_MAPPER = MysqlUserDao::mapUser;
    private static final RowMapper<Role> ROLE_MAPPER = MysqlUserDao::mapRole;
    private static final RowMapper<String> CODE_MAPPER = resultSet -> resultSet.getString(1);

    /** 注入本族数据源，DAO 自己不建连接，连接池由单例统一管理。 */
    public MysqlUserDao(DataSource dataSource) {
        super(dataSource);
    }

    /** 按主键查一条，查不到返回 null。 */
    @Override
    public User findById(long id) {
        return executor.queryOne(SQL_FIND_BY_ID, USER_MAPPER, id);
    }

    /** 按登录名查一条，登录流程与重名检查都走这里。 */
    @Override
    public User findByUsername(String username) {
        return executor.queryOne(SQL_FIND_BY_USERNAME, USER_MAPPER, username);
    }

    /** 查询全部用户，按主键升序。 */
    @Override
    public List<User> findAll() {
        return executor.queryList(SQL_FIND_ALL, USER_MAPPER);
    }

    /**
     * 插入用户。创建时间由应用层给值并回填到实体，主键由数据库生成后回填，
     * 因此调用方拿到的对象在插入之后就带有完整信息，不需要再查一次。
     */
    @Override
    public long insert(User user) {
        LocalDateTime createTime = resolveCreateTime(user);
        long id = executor.insert(SQL_INSERT, user.getUsername(), user.getPasswordHash(),
                user.getEmail(), user.getStatus().getCode(), createTime);
        user.setId(id);
        return id;
    }

    /** 按主键更新全部可变字段，返回是否命中了记录。 */
    @Override
    public boolean update(User user) {
        return executor.update(SQL_UPDATE, user.getUsername(), user.getPasswordHash(),
                user.getEmail(), user.getStatus().getCode(), user.getId()) > 0;
    }

    /** 按主键删除，用户的角色绑定由外键级联删除。 */
    @Override
    public boolean deleteById(long id) {
        return executor.update(SQL_DELETE, id) > 0;
    }

    /**
     * 授予角色。
     *
     * 重复授权与主体不存在是两种不同情况，处理也不同：
     * 重复授权说明“你要求的事已经成立”，返回 false 表示无变化，不该让调用方进异常分支；
     * 用户或角色不存在说明“这件事做不了”，由外键异常照常向上抛。
     *
     * 这样划分还有一个好处：不需要写 INSERT IGNORE 或 ON DUPLICATE KEY 这类方言语法，
     * 两族可以共用同一段 Java 代码。
     */
    @Override
    public boolean assignRole(long userId, long roleId) {
        try {
            executor.update(SQL_ASSIGN_ROLE, userId, roleId);
            return true;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    /** 撤销角色，返回是否真的删掉了关联行；没删到说明本来就没有这条授权。 */
    @Override
    public boolean revokeRole(long userId, long roleId) {
        return executor.update(SQL_REVOKE_ROLE, userId, roleId) > 0;
    }

    /** 查用户的角色。用户不存在时返回空列表，与“没有角色”是同一个结果。 */
    @Override
    public List<Role> findRolesByUserId(long userId) {
        return executor.queryList(SQL_ROLES_OF_USER, ROLE_MAPPER, userId);
    }

    /**
     * 查用户最终的权限码。这条查询是 DAO 接口是否够用的试金石：
     * 如果接口只提供单表查询，这段四表关联就要由上层拼装，既多几次往返，也把业务拼装逻辑推到了数据访问层外面。
     */
    @Override
    public List<String> findPermissionCodesByUserId(long userId) {
        return executor.queryList(SQL_PERMISSION_CODES, CODE_MAPPER, userId);
    }

    /**
     * 创建时间由应用层给出：实体没带就用当前时刻并回填，
     * 这样两族写入的值完全一致，也不依赖数据库的时区语义。
     */
    private static LocalDateTime resolveCreateTime(User user) {
        LocalDateTime createTime = user.getCreateTime() != null
                ? user.getCreateTime().withNano(0)
                : LocalDateTime.now().withNano(0);
        user.setCreateTime(createTime);
        return createTime;
    }

    /**
     * 行转实体。数据库列名是下划线风格，Java 字段是驼峰风格，映射只在这里做一次，
     * 其余代码看到的都是 Java 命名，不必关心列名长什么样。
     *
     * 时间列用 getObject(col, LocalDateTime.class) 直接取，因为 MySQL 的 DATETIME 是真日期类型。
     */
    private static User mapUser(ResultSet resultSet) throws SQLException {
        User user = new User();
        user.setId(resultSet.getLong("id"));
        user.setUsername(resultSet.getString("username"));
        user.setPasswordHash(resultSet.getString("password_hash"));
        user.setEmail(resultSet.getString("email"));
        user.setStatus(UserStatus.fromCode(resultSet.getInt("status")));
        user.setCreateTime(resultSet.getObject("create_time", LocalDateTime.class));
        return user;
    }

    /** 角色行转实体，用于“查用户的角色”这条联表查询。 */
    private static Role mapRole(ResultSet resultSet) throws SQLException {
        Role role = new Role();
        role.setId(resultSet.getLong("id"));
        role.setRoleName(resultSet.getString("role_name"));
        role.setDescription(resultSet.getString("description"));
        role.setCreateTime(resultSet.getObject("create_time", LocalDateTime.class));
        return role;
    }
}

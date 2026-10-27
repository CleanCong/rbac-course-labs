package com.rbac.dao.impl.sqlite;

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
 * SQLite 族的用户 DAO。
 *
 * 与 MySQL 族的差别只有两处：时间列是 TEXT 需要自己解析，以及错误消息的格式不同（后者由翻译器吸收）。
 * SQL 语句本身两族是可以共用的，这也是当初把 SQL 当作“数据”而不是“代码”来看待的结果。
 */
public final class SqliteUserDao extends SqliteDaoSupport implements UserDao {

    /** 查询列清单集中定义，保证各条 SQL 的列顺序与行映射一致。 */
    private static final String COLUMNS = "id, username, password_hash, email, status, create_time";

    /** 按主键查，走主键索引。 */
    private static final String SQL_FIND_BY_ID = "SELECT " + COLUMNS + " FROM users WHERE id = ?";
    /** 按登录名查，走 uk_users_username 唯一索引；该索引建了 NOCASE 排序规则，大小写视为同一个。 */
    private static final String SQL_FIND_BY_USERNAME = "SELECT " + COLUMNS + " FROM users WHERE username = ?";
    /** 全量查询，按主键排序，保证与 MySQL 族输出顺序一致。 */
    private static final String SQL_FIND_ALL = "SELECT " + COLUMNS + " FROM users ORDER BY id";
    /** 插入用户。主键由 INTEGER PRIMARY KEY AUTOINCREMENT 生成，这里不指定 id。 */
    private static final String SQL_INSERT = "INSERT INTO users (username, password_hash, email, status, create_time)"
            + " VALUES (?, ?, ?, ?, ?)";
    /** 更新用户，参数顺序与实体字段对应，id 作为条件放在最后。 */
    private static final String SQL_UPDATE = "UPDATE users SET username = ?, password_hash = ?, email = ?, status = ?"
            + " WHERE id = ?";
    /** 删除用户。关联角色由外键的 ON DELETE CASCADE 处理，前提是连接上开了 PRAGMA。 */
    private static final String SQL_DELETE = "DELETE FROM users WHERE id = ?";
    /** 授予角色。撞唯一约束说明已经授过，由调用方转成“无变化”。 */
    private static final String SQL_ASSIGN_ROLE = "INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)";
    /** 撤销角色。受影响行数为 0 表示本来就没有这条授权。 */
    private static final String SQL_REVOKE_ROLE = "DELETE FROM user_roles WHERE user_id = ? AND role_id = ?";
    /** 查用户拥有的角色，从 user_roles 出发关联 roles。 */
    private static final String SQL_ROLES_OF_USER = "SELECT r.id, r.role_name, r.description, r.create_time"
            + " FROM roles r JOIN user_roles ur ON ur.role_id = r.id WHERE ur.user_id = ? ORDER BY r.id";
    /**
     * 查用户最终的权限码，跨四张表。一个用户可能有多个角色，权限会重叠，所以用 DISTINCT 去重，
     * 否则同一条权限会出现多次，上层判断“有没有这个权限”时容易误以为数据重复。
     */
    private static final String SQL_PERMISSION_CODES = "SELECT DISTINCT p.perm_code FROM permissions p"
            + " JOIN role_permissions rp ON rp.permission_id = p.id"
            + " JOIN user_roles ur ON ur.role_id = rp.role_id WHERE ur.user_id = ? ORDER BY p.perm_code";

    private static final RowMapper<User> USER_MAPPER = SqliteUserDao::mapUser;
    private static final RowMapper<Role> ROLE_MAPPER = SqliteUserDao::mapRole;
    private static final RowMapper<String> CODE_MAPPER = resultSet -> resultSet.getString(1);

    /** 注入本族数据源，DAO 自己不建连接。 */
    public SqliteUserDao(DataSource dataSource) {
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

    /** 插入用户。主键与创建时间在插入后回填到实体，调用方拿到的是完整对象。 */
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

    /** 授予角色。重复授权返回 false，主体不存在则由外键异常向上传播，界线与 MySQL 族一致。 */
    @Override
    public boolean assignRole(long userId, long roleId) {
        try {
            executor.update(SQL_ASSIGN_ROLE, userId, roleId);
            return true;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    /** 撤销角色，返回是否真的删掉了关联行。 */
    @Override
    public boolean revokeRole(long userId, long roleId) {
        return executor.update(SQL_REVOKE_ROLE, userId, roleId) > 0;
    }

    /** 查用户的角色，用户不存在时返回空列表。 */
    @Override
    public List<Role> findRolesByUserId(long userId) {
        return executor.queryList(SQL_ROLES_OF_USER, ROLE_MAPPER, userId);
    }

    /** 查用户最终的权限码，跨四表关联并去重。 */
    @Override
    public List<String> findPermissionCodesByUserId(long userId) {
        return executor.queryList(SQL_PERMISSION_CODES, CODE_MAPPER, userId);
    }

    /**
     * 创建时间由应用层给出。SQLite 的 CURRENT_TIMESTAMP 返回的是 UTC 时间，
     * 与 MySQL 按会话时区取值的语义不同，同一操作会差 8 小时；
     * 统一由应用生成之后，这个差异就不会出现在数据里。
     */
    private static LocalDateTime resolveCreateTime(User user) {
        LocalDateTime createTime = user.getCreateTime() != null
                ? user.getCreateTime().withNano(0)
                : LocalDateTime.now().withNano(0);
        user.setCreateTime(createTime);
        return createTime;
    }

    /** 行转实体。时间列是 TEXT，交给父类的 readTime 解析成日期对象。 */
    private static User mapUser(ResultSet resultSet) throws SQLException {
        User user = new User();
        user.setId(resultSet.getLong("id"));
        user.setUsername(resultSet.getString("username"));
        user.setPasswordHash(resultSet.getString("password_hash"));
        user.setEmail(resultSet.getString("email"));
        user.setStatus(UserStatus.fromCode(resultSet.getInt("status")));
        user.setCreateTime(readTime(resultSet, "create_time"));
        return user;
    }

    /** 角色行转实体，用于“查用户的角色”这条联表查询。 */
    private static Role mapRole(ResultSet resultSet) throws SQLException {
        Role role = new Role();
        role.setId(resultSet.getLong("id"));
        role.setRoleName(resultSet.getString("role_name"));
        role.setDescription(resultSet.getString("description"));
        role.setCreateTime(readTime(resultSet, "create_time"));
        return role;
    }
}

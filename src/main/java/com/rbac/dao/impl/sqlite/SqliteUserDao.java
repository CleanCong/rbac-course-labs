package com.rbac.dao.impl.sqlite;

import com.rbac.dao.UserDao;
import com.rbac.dao.impl.Conditions;
import com.rbac.dao.impl.RowMapper;
import com.rbac.exception.DuplicateKeyException;
import com.rbac.model.Permission;
import com.rbac.model.PermissionGrant;
import com.rbac.model.Role;
import com.rbac.model.RoleStatus;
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
    /** 不带过滤条件的分页查询。SQLite 同样支持 LIMIT ? OFFSET ?，与 MySQL 写法一致。 */
    private static final String SQL_FIND_PAGED = "SELECT " + COLUMNS + " FROM users ORDER BY id LIMIT ? OFFSET ?";
    /** 带关键字的分页查询，登录名与邮箱任一命中即可。 */
    private static final String SQL_FIND_BY_KEYWORD = "SELECT " + COLUMNS + " FROM users"
            + " WHERE username LIKE ? " + Conditions.escapeClause()
            + " OR email LIKE ? " + Conditions.escapeClause()
            + " ORDER BY id LIMIT ? OFFSET ?";
    /** 不带过滤条件时统计总数。 */
    private static final String SQL_COUNT_ALL = "SELECT COUNT(*) FROM users";
    /** 带关键字的统计，过滤条件与查询语句逐字一致，否则总数与列表对不上。 */
    private static final String SQL_COUNT_BY_KEYWORD = "SELECT COUNT(*) FROM users"
            + " WHERE username LIKE ? " + Conditions.escapeClause()
            + " OR email LIKE ? " + Conditions.escapeClause();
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
    /** 清空用户的全部角色绑定。 */
    private static final String SQL_DELETE_ROLES_OF_USER = "DELETE FROM user_roles WHERE user_id = ?";
    /** 查用户拥有的角色，从 user_roles 出发关联 roles。 */
    private static final String SQL_ROLES_OF_USER = "SELECT r.id, r.role_name, r.role_code, r.description, r.status, r.create_time"
            + " FROM roles r JOIN user_roles ur ON ur.role_id = r.id WHERE ur.user_id = ? ORDER BY r.id";
    /**
     * 查用户最终的权限码，跨四张表。一个用户可能有多个角色，权限会重叠，所以用 DISTINCT 去重，
     * 否则同一条权限会出现多次，上层判断“有没有这个权限”时容易误以为数据重复。
     *
     * 关联 roles 是为了过滤掉被禁用的角色：角色还挂在用户身上，但不再贡献权限。
     */
    private static final String SQL_PERMISSION_CODES = "SELECT DISTINCT p.perm_code FROM permissions p"
            + " JOIN role_permissions rp ON rp.permission_id = p.id"
            + " JOIN user_roles ur ON ur.role_id = rp.role_id"
            + " JOIN roles r ON r.id = ur.role_id"
            + " WHERE ur.user_id = ? AND r.status = 1 ORDER BY p.perm_code";

    /**
     * 与上面同一条关联路径，把整行取回来。
     *
     * 权限继承要判断每条授予是组还是叶子、父节点是谁、有没有标覆盖，
     * 这些信息在只有权限码的时候拿不到。
     */
    private static final String SQL_PERMISSION_GRANTS = "SELECT DISTINCT p.id, p.parent_id, p.perm_code,"
            + " p.perm_name, p.resource, p.action, p.override_parent, p.create_time, rp.effect FROM permissions p"
            + " JOIN role_permissions rp ON rp.permission_id = p.id"
            + " JOIN user_roles ur ON ur.role_id = rp.role_id"
            + " JOIN roles r ON r.id = ur.role_id"
            + " WHERE ur.user_id = ? AND r.status = 1 ORDER BY p.id, rp.effect";

    private static final RowMapper<User> USER_MAPPER = SqliteUserDao::mapUser;
    private static final RowMapper<Role> ROLE_MAPPER = SqliteUserDao::mapRole;
    private static final RowMapper<String> CODE_MAPPER = resultSet -> resultSet.getString(1);

    /** 授予记录的行映射。 */
    private static final RowMapper<Permission> PERMISSION_MAPPER = SqliteUserDao::mapPermission;
    private static final RowMapper<PermissionGrant> GRANT_MAPPER = SqliteUserDao::mapGrant;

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

    /** 按关键字分页查询。有无线索走两条 SQL，避免 OR 条件让索引失效。 */
    @Override
    public List<User> findByCondition(String keyword, int offset, int limit) {
        if (!Conditions.hasText(keyword)) {
            return executor.queryList(SQL_FIND_PAGED, USER_MAPPER, limit, offset);
        }
        String pattern = Conditions.likePattern(keyword);
        return executor.queryList(SQL_FIND_BY_KEYWORD, USER_MAPPER, pattern, pattern, limit, offset);
    }

    /** 统计总数。SQLite 的 COUNT(*) 返回 INTEGER，按 long 读即可。 */
    @Override
    public long countByCondition(String keyword) {
        if (!Conditions.hasText(keyword)) {
            Long total = executor.queryOne(SQL_COUNT_ALL, resultSet -> resultSet.getLong(1));
            return total == null ? 0L : total;
        }
        String pattern = Conditions.likePattern(keyword);
        Long total = executor.queryOne(SQL_COUNT_BY_KEYWORD, resultSet -> resultSet.getLong(1), pattern, pattern);
        return total == null ? 0L : total;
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

    /** 清空用户的角色绑定，返回删除的行数。 */
    @Override
    public int deleteRolesByUserId(long userId) {
        return executor.update(SQL_DELETE_ROLES_OF_USER, userId);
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

    /** 用户的全部授权记录，带状态。 */
    @Override
    public List<PermissionGrant> findPermissionGrants(long userId) {
        return executor.queryList(SQL_PERMISSION_GRANTS, GRANT_MAPPER, userId);
    }

    /** 授权记录行转实体，时间列交给 readTime。 */
    private static PermissionGrant mapGrant(ResultSet resultSet) throws SQLException {
        return new PermissionGrant(mapPermission(resultSet),
                "DENY".equalsIgnoreCase(resultSet.getString("effect")));
    }

    /** 授予记录行转实体。时间列交给 readTime，与权限 DAO 的处理保持一致。 */
    private static Permission mapPermission(ResultSet resultSet) throws SQLException {
        Permission permission = new Permission();
        permission.setId(resultSet.getLong("id"));
        long rawParentId = resultSet.getLong("parent_id");
        permission.setParentId(resultSet.wasNull() ? null : rawParentId);
        permission.setPermCode(resultSet.getString("perm_code"));
        permission.setPermName(resultSet.getString("perm_name"));
        permission.setResource(resultSet.getString("resource"));
        permission.setAction(resultSet.getString("action"));
        permission.setOverrideParent(resultSet.getInt("override_parent") == 1);
        permission.setCreateTime(readTime(resultSet, "create_time"));
        return permission;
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
        role.setRoleCode(resultSet.getString("role_code"));
        role.setDescription(resultSet.getString("description"));
        role.setStatus(RoleStatus.fromCode(resultSet.getInt("status")));
        role.setCreateTime(readTime(resultSet, "create_time"));
        return role;
    }
}

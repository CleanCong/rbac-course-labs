package com.rbac.dao.impl.mysql;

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
    /** 不带过滤条件的分页查询。LIMIT ? OFFSET ? 两族写法相同。 */
    private static final String SQL_FIND_PAGED = "SELECT " + COLUMNS + " FROM users ORDER BY id LIMIT ? OFFSET ?";
    /** 带关键字的分页查询，登录名与邮箱任一命中即可。ESCAPE 子句的转义符与 Conditions 保持一致。 */
    private static final String SQL_FIND_BY_KEYWORD = "SELECT " + COLUMNS + " FROM users"
            + " WHERE username LIKE ? " + Conditions.escapeClause()
            + " OR email LIKE ? " + Conditions.escapeClause()
            + " ORDER BY id LIMIT ? OFFSET ?";
    /** 不带过滤条件时统计总数。 */
    private static final String SQL_COUNT_ALL = "SELECT COUNT(*) FROM users";
    /** 带关键字的统计，过滤条件必须与查询语句逐字一致，否则总数与列表对不上。 */
    private static final String SQL_COUNT_BY_KEYWORD = "SELECT COUNT(*) FROM users"
            + " WHERE username LIKE ? " + Conditions.escapeClause()
            + " OR email LIKE ? " + Conditions.escapeClause();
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
    /** 清空用户的全部角色绑定，用于“整体替换”式的重新分配。 */
    private static final String SQL_DELETE_ROLES_OF_USER = "DELETE FROM user_roles WHERE user_id = ?";
    /** 查用户拥有的角色，按 user_roles 走到 roles，用主键索引取用户侧。 */
    private static final String SQL_ROLES_OF_USER = "SELECT r.id, r.role_name, r.role_code, r.description, r.status, r.create_time"
            + " FROM roles r JOIN user_roles ur ON ur.role_id = r.id WHERE ur.user_id = ? ORDER BY r.id";
    /**
     * 查用户最终的权限码，跨四张表：users 的角色在 user_roles，角色的权限在 role_permissions，
     * 权限码在 permissions。一个用户可能同时拥有多个角色，权限会重叠，所以必须 DISTINCT 去重。
     *
     * 多关联一次 roles 是为了带出状态：禁用的角色应当留在用户身上（界面上还能看到），
     * 但不能再贡献权限。这个过滤必须写在 SQL 里，放到业务层遍历时判断会把已失效的权限码也带出来。
     */
    private static final String SQL_PERMISSION_CODES = "SELECT DISTINCT p.perm_code FROM permissions p"
            + " JOIN role_permissions rp ON rp.permission_id = p.id"
            + " JOIN user_roles ur ON ur.role_id = rp.role_id"
            + " JOIN roles r ON r.id = ur.role_id"
            + " WHERE ur.user_id = ? AND r.status = 1 ORDER BY p.perm_code";

    /**
     * 与上面同一条关联路径，只是把整行取回来。
     *
     * 权限继承需要知道每条授予是组还是叶子、父节点是谁、有没有标覆盖，
     * 只有权限码的话这些判断都得再查一次库，等于把一次查询摊成 N 次。
     */
    private static final String SQL_PERMISSION_GRANTS = "SELECT DISTINCT p.id, p.parent_id, p.perm_code,"
            + " p.perm_name, p.resource, p.action, p.override_parent, p.create_time, rp.effect FROM permissions p"
            + " JOIN role_permissions rp ON rp.permission_id = p.id"
            + " JOIN user_roles ur ON ur.role_id = rp.role_id"
            + " JOIN roles r ON r.id = ur.role_id"
            + " WHERE ur.user_id = ? AND r.status = 1 ORDER BY p.id, rp.effect";

    private static final RowMapper<User> USER_MAPPER = MysqlUserDao::mapUser;
    private static final RowMapper<Role> ROLE_MAPPER = MysqlUserDao::mapRole;
    private static final RowMapper<String> CODE_MAPPER = resultSet -> resultSet.getString(1);

    /** 授予记录的行映射，字段清单与权限 DAO 保持一致。 */
    private static final RowMapper<Permission> PERMISSION_MAPPER = MysqlUserDao::mapPermission;
    private static final RowMapper<PermissionGrant> GRANT_MAPPER = MysqlUserDao::mapGrant;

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
     * 按关键字分页查询。
     *
     * 有没有关键字对应两条不同的 SQL，而不是在同一条里写 “? IS NULL OR …”：
     * 后者会让优化器无法使用索引，数据量一大就能看出差别。
     */
    @Override
    public List<User> findByCondition(String keyword, int offset, int limit) {
        if (!Conditions.hasText(keyword)) {
            return executor.queryList(SQL_FIND_PAGED, USER_MAPPER, limit, offset);
        }
        String pattern = Conditions.likePattern(keyword);
        return executor.queryList(SQL_FIND_BY_KEYWORD, USER_MAPPER, pattern, pattern, limit, offset);
    }

    /** 统计总数，供业务层算总页数。过滤条件与查询语句保持一致，否则会出现“有数据但总数为 0”。 */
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

    /** 清空用户的角色绑定。删掉多少行都算正常，返回行数只是给日志与断言用。 */
    @Override
    public int deleteRolesByUserId(long userId) {
        return executor.update(SQL_DELETE_ROLES_OF_USER, userId);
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

    /** 用户的全部授权记录，带状态。 */
    @Override
    public List<PermissionGrant> findPermissionGrants(long userId) {
        return executor.queryList(SQL_PERMISSION_GRANTS, GRANT_MAPPER, userId);
    }

    /** 授权记录行转实体，权限部分复用行映射，状态从 effect 列读。 */
    private static PermissionGrant mapGrant(ResultSet resultSet) throws SQLException {
        return new PermissionGrant(mapPermission(resultSet),
                "DENY".equalsIgnoreCase(resultSet.getString("effect")));
    }

    /** 授予记录行转实体，字段与权限 DAO 的行映射保持一致。 */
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
        permission.setCreateTime(resultSet.getObject("create_time", LocalDateTime.class));
        return permission;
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
        role.setRoleCode(resultSet.getString("role_code"));
        role.setDescription(resultSet.getString("description"));
        role.setStatus(RoleStatus.fromCode(resultSet.getInt("status")));
        role.setCreateTime(resultSet.getObject("create_time", LocalDateTime.class));
        return role;
    }
}

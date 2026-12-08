package com.rbac.dao.impl.mysql;

import com.rbac.dao.RoleDao;
import com.rbac.dao.impl.Conditions;
import com.rbac.dao.impl.RowMapper;
import com.rbac.exception.DuplicateKeyException;
import com.rbac.model.Permission;
import com.rbac.model.PermissionGrant;
import com.rbac.model.Role;
import com.rbac.model.RoleStatus;

import javax.sql.DataSource;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

/**
 * MySQL 族的角色 DAO。
 *
 * 角色这一层是“权限的集合”：给角色分配权限，再把人挂到角色上，
 * 这样授权只需要改关联表，不必为每个人单独配置权限。
 */
public final class MysqlRoleDao extends MysqlDaoSupport implements RoleDao {

    /** 查询列清单，与行映射保持一致。 */
    private static final String COLUMNS = "id, role_name, role_code, description, status, create_time";

    /** 按主键查。 */
    private static final String SQL_FIND_BY_ID = "SELECT " + COLUMNS + " FROM roles WHERE id = ?";
    /** 按角色名查，走 uk_roles_role_name 唯一索引。 */
    private static final String SQL_FIND_BY_NAME = "SELECT " + COLUMNS + " FROM roles WHERE role_name = ?";
    /** 全量查询，按主键排序保证两族输出一致。 */
    private static final String SQL_FIND_ALL = "SELECT " + COLUMNS + " FROM roles ORDER BY id";
    /** 不带过滤条件的分页查询。 */
    private static final String SQL_FIND_PAGED = "SELECT " + COLUMNS + " FROM roles ORDER BY id LIMIT ? OFFSET ?";
    /** 带关键字的分页查询，角色名与说明任一命中即可。 */
    private static final String SQL_FIND_BY_KEYWORD = "SELECT " + COLUMNS + " FROM roles"
            + " WHERE role_name LIKE ? " + Conditions.escapeClause()
            + " OR description LIKE ? " + Conditions.escapeClause()
            + " ORDER BY id LIMIT ? OFFSET ?";
    /** 不带过滤条件时统计总数。 */
    private static final String SQL_COUNT_ALL = "SELECT COUNT(*) FROM roles";
    /** 带关键字的统计，过滤条件与查询语句一致。 */
    private static final String SQL_COUNT_BY_KEYWORD = "SELECT COUNT(*) FROM roles"
            + " WHERE role_name LIKE ? " + Conditions.escapeClause()
            + " OR description LIKE ? " + Conditions.escapeClause();
    /** 新增角色。状态在建表时有默认值 1，这里显式写入，避免依赖默认值。 */
    private static final String SQL_INSERT = "INSERT INTO roles (role_name, role_code, description, status, create_time)"
            + " VALUES (?, ?, ?, ?, ?)";
    /** 修改角色名、描述与状态。角色名有唯一约束，改名撞名会抛唯一冲突。 */
    private static final String SQL_UPDATE = "UPDATE roles SET role_name = ?, role_code = ?, description = ?, status = ?"
            + " WHERE id = ?";
    /** 删除角色。关联的授权记录与用户绑定由外键级联删除处理。 */
    private static final String SQL_DELETE = "DELETE FROM roles WHERE id = ?";
    /** 只改状态，用于启用与禁用。 */
    private static final String SQL_UPDATE_STATUS = "UPDATE roles SET status = ? WHERE id = ?";
    /** 给角色分配权限。重复分配撞复合主键，由调用方转成“无变化”。 */
    private static final String SQL_ASSIGN_PERMISSION = "INSERT INTO role_permissions (role_id, permission_id)"
            + " VALUES (?, ?)";
    /**
     * 写授权记录并指定状态。重复时改状态而不是报错：
     * 把某条权限从授予改成拒绝是一次正当操作，不该逼调用方先删再插。
     */
    private static final String SQL_UPSERT_PERMISSION = "INSERT INTO role_permissions (role_id, permission_id,"
            + " effect) VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE effect = VALUES(effect)";
    /** 角色的全部授权记录，带状态。 */
    private static final String SQL_GRANTS_OF_ROLE = "SELECT p.id, p.parent_id, p.perm_code, p.perm_name,"
            + " p.resource, p.action, p.override_parent, p.create_time, rp.effect FROM permissions p"
            + " JOIN role_permissions rp ON rp.permission_id = p.id WHERE rp.role_id = ? ORDER BY p.id";
    /** 撤销角色上的某条权限。 */
    private static final String SQL_REVOKE_PERMISSION = "DELETE FROM role_permissions"
            + " WHERE role_id = ? AND permission_id = ?";
    /** 清空角色上的全部权限，用于整体替换式的重新分配。 */
    private static final String SQL_DELETE_PERMISSIONS_OF_ROLE = "DELETE FROM role_permissions WHERE role_id = ?";
    /** 查角色拥有的权限，用于“这个角色能做什么”的展示与核对。 */
    private static final String SQL_PERMISSIONS_OF_ROLE = "SELECT p.id, p.parent_id, p.perm_code, p.perm_name,"
            + " p.resource, p.action, p.override_parent, p.create_time FROM permissions p"
            + " JOIN role_permissions rp ON rp.permission_id = p.id WHERE rp.role_id = ? ORDER BY p.id";

    private static final RowMapper<Role> ROLE_MAPPER = MysqlRoleDao::mapRole;
    private static final RowMapper<Permission> PERMISSION_MAPPER = MysqlRoleDao::mapPermission;
    private static final RowMapper<PermissionGrant> GRANT_MAPPER = MysqlRoleDao::mapGrant;

    /** 注入本族数据源，三个 DAO 共用同一个池。 */
    public MysqlRoleDao(DataSource dataSource) {
        super(dataSource);
    }

    /** 按主键查角色，不存在返回 null。 */
    @Override
    public Role findById(long id) {
        return executor.queryOne(SQL_FIND_BY_ID, ROLE_MAPPER, id);
    }

    /** 按角色名查，走唯一索引，常用于“角色是否存在”的判断。 */
    @Override
    public Role findByRoleName(String roleName) {
        return executor.queryOne(SQL_FIND_BY_NAME, ROLE_MAPPER, roleName);
    }

    /** 查询全部角色，按主键升序。 */
    @Override
    public List<Role> findAll() {
        return executor.queryList(SQL_FIND_ALL, ROLE_MAPPER);
    }

    /** 按关键字分页查询。说明列允许为空，NULL 不参与 LIKE 匹配，不影响其他条件的命中。 */
    @Override
    public List<Role> findByCondition(String keyword, int offset, int limit) {
        if (!Conditions.hasText(keyword)) {
            return executor.queryList(SQL_FIND_PAGED, ROLE_MAPPER, limit, offset);
        }
        String pattern = Conditions.likePattern(keyword);
        return executor.queryList(SQL_FIND_BY_KEYWORD, ROLE_MAPPER, pattern, pattern, limit, offset);
    }

    /** 统计总数，过滤条件与查询语句一致。 */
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

    /** 新增角色，创建时间由应用给值并回填。状态未指定时按启用处理，与建表默认值一致。 */
    @Override
    public long insert(Role role) {
        LocalDateTime createTime = role.getCreateTime() != null
                ? role.getCreateTime().withNano(0)
                : LocalDateTime.now().withNano(0);
        role.setCreateTime(createTime);
        RoleStatus status = role.getStatus() != null ? role.getStatus() : RoleStatus.ENABLED;
        role.setStatus(status);
        String roleCode = role.getRoleCode();
        if (roleCode == null || roleCode.trim().isEmpty()) {
            roleCode = role.getRoleName();
        }
        role.setRoleCode(roleCode);
        long id = executor.insert(SQL_INSERT, role.getRoleName(), roleCode, role.getDescription(),
                status.getCode(), createTime);
        role.setId(id);
        return id;
    }

    /** 修改角色名、描述与状态。实体没带状态时保留原值，避免一次改名把禁用的角色意外启用。 */
    @Override
    public boolean update(Role role) {
        RoleStatus status = role.getStatus();
        String roleCode = role.getRoleCode();
        if (status == null || roleCode == null || roleCode.trim().isEmpty()) {
            Role existing = findById(role.getId());
            if (status == null) {
                status = existing != null ? existing.getStatus() : RoleStatus.ENABLED;
                role.setStatus(status);
            }
            if (roleCode == null || roleCode.trim().isEmpty()) {
                roleCode = existing != null && existing.getRoleCode() != null
                        ? existing.getRoleCode() : role.getRoleName();
                role.setRoleCode(roleCode);
            }
        }
        return executor.update(SQL_UPDATE, role.getRoleName(), roleCode, role.getDescription(),
                status.getCode(), role.getId()) > 0;
    }

    /** 删除角色。该角色上的授权与用户绑定由外键级联删除。 */
    @Override
    public boolean deleteById(long id) {
        return executor.update(SQL_DELETE, id) > 0;
    }

    /** 给角色分配权限；重复分配返回 false，不当作错误。 */
    @Override
    public boolean assignPermission(long roleId, long permissionId) {
        try {
            executor.update(SQL_ASSIGN_PERMISSION, roleId, permissionId);
            return true;
        } catch (DuplicateKeyException e) {
            return false;
        }
    }

    /** 撤销角色上的某条权限，返回是否真的删掉了。 */
    @Override
    public boolean revokePermission(long roleId, long permissionId) {
        return executor.update(SQL_REVOKE_PERMISSION, roleId, permissionId) > 0;
    }

    /** 清空角色上的权限绑定，返回删除的行数。 */
    @Override
    public int deletePermissionsByRoleId(long roleId) {
        return executor.update(SQL_DELETE_PERMISSIONS_OF_ROLE, roleId);
    }

    /** 只更新状态。返回 false 表示角色不存在。 */
    @Override
    public boolean updateStatus(long roleId, int status) {
        return executor.update(SQL_UPDATE_STATUS, status, roleId) > 0;
    }

    /** 查角色拥有的权限，按主键升序。 */
    @Override
    public List<Permission> findPermissionsByRoleId(long roleId) {
        return executor.queryList(SQL_PERMISSIONS_OF_ROLE, PERMISSION_MAPPER, roleId);
    }

    /** 写一条带状态的授权记录。 */
    @Override
    public boolean assignPermission(long roleId, long permissionId, boolean denied) {
        return executor.update(SQL_UPSERT_PERMISSION, roleId, permissionId, denied ? "DENY" : "GRANT") > 0;
    }

    /** 角色的全部授权记录，带授予/拒绝状态。 */
    @Override
    public List<PermissionGrant> findGrantsByRoleId(long roleId) {
        return executor.queryList(SQL_GRANTS_OF_ROLE, GRANT_MAPPER, roleId);
    }

    /** 角色行转实体。 */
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

    /** 权限行转实体，用于“查角色的权限”。 */
    private static Permission mapPermission(ResultSet resultSet) throws SQLException {
        Permission permission = new Permission();
        permission.setId(resultSet.getLong("id"));
        permission.setPermCode(resultSet.getString("perm_code"));
        permission.setPermName(resultSet.getString("perm_name"));
        permission.setResource(resultSet.getString("resource"));
        permission.setAction(resultSet.getString("action"));
        permission.setCreateTime(resultSet.getObject("create_time", LocalDateTime.class));
        return permission;
    }

    /** 授权记录行转实体：权限部分复用权限映射，状态从 effect 列读。 */
    private static PermissionGrant mapGrant(ResultSet resultSet) throws SQLException {
        return new PermissionGrant(mapPermission(resultSet),
                "DENY".equalsIgnoreCase(resultSet.getString("effect")));
    }
}

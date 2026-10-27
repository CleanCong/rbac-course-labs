package com.rbac.dao.impl.mysql;

import com.rbac.dao.RoleDao;
import com.rbac.dao.impl.RowMapper;
import com.rbac.exception.DuplicateKeyException;
import com.rbac.model.Permission;
import com.rbac.model.Role;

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
    private static final String COLUMNS = "id, role_name, description, create_time";

    /** 按主键查。 */
    private static final String SQL_FIND_BY_ID = "SELECT " + COLUMNS + " FROM roles WHERE id = ?";
    /** 按角色名查，走 uk_roles_role_name 唯一索引。 */
    private static final String SQL_FIND_BY_NAME = "SELECT " + COLUMNS + " FROM roles WHERE role_name = ?";
    /** 全量查询，按主键排序保证两族输出一致。 */
    private static final String SQL_FIND_ALL = "SELECT " + COLUMNS + " FROM roles ORDER BY id";
    /** 新增角色。描述允许为空，因此不参与非空约束。 */
    private static final String SQL_INSERT = "INSERT INTO roles (role_name, description, create_time)"
            + " VALUES (?, ?, ?)";
    /** 修改角色名与描述。角色名有唯一约束，改名撞名会抛唯一冲突。 */
    private static final String SQL_UPDATE = "UPDATE roles SET role_name = ?, description = ? WHERE id = ?";
    /** 删除角色。关联的授权记录与用户绑定由外键级联删除处理。 */
    private static final String SQL_DELETE = "DELETE FROM roles WHERE id = ?";
    /** 给角色分配权限。重复分配撞复合主键，由调用方转成“无变化”。 */
    private static final String SQL_ASSIGN_PERMISSION = "INSERT INTO role_permissions (role_id, permission_id)"
            + " VALUES (?, ?)";
    /** 撤销角色上的某条权限。 */
    private static final String SQL_REVOKE_PERMISSION = "DELETE FROM role_permissions"
            + " WHERE role_id = ? AND permission_id = ?";
    /** 查角色拥有的权限，用于“这个角色能做什么”的展示与核对。 */
    private static final String SQL_PERMISSIONS_OF_ROLE = "SELECT p.id, p.perm_code, p.perm_name, p.resource,"
            + " p.action, p.create_time FROM permissions p"
            + " JOIN role_permissions rp ON rp.permission_id = p.id WHERE rp.role_id = ? ORDER BY p.id";

    private static final RowMapper<Role> ROLE_MAPPER = MysqlRoleDao::mapRole;
    private static final RowMapper<Permission> PERMISSION_MAPPER = MysqlRoleDao::mapPermission;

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

    /** 新增角色，创建时间由应用给值并回填。 */
    @Override
    public long insert(Role role) {
        LocalDateTime createTime = role.getCreateTime() != null
                ? role.getCreateTime().withNano(0)
                : LocalDateTime.now().withNano(0);
        role.setCreateTime(createTime);
        long id = executor.insert(SQL_INSERT, role.getRoleName(), role.getDescription(), createTime);
        role.setId(id);
        return id;
    }

    /** 修改角色名与描述。角色名有唯一约束，撞名会抛唯一冲突。 */
    @Override
    public boolean update(Role role) {
        return executor.update(SQL_UPDATE, role.getRoleName(), role.getDescription(), role.getId()) > 0;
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

    /** 查角色拥有的权限，按主键升序。 */
    @Override
    public List<Permission> findPermissionsByRoleId(long roleId) {
        return executor.queryList(SQL_PERMISSIONS_OF_ROLE, PERMISSION_MAPPER, roleId);
    }

    /** 角色行转实体。 */
    private static Role mapRole(ResultSet resultSet) throws SQLException {
        Role role = new Role();
        role.setId(resultSet.getLong("id"));
        role.setRoleName(resultSet.getString("role_name"));
        role.setDescription(resultSet.getString("description"));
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
}

package com.rbac.dao.impl.sqlite;

import com.rbac.dao.PermissionDao;
import com.rbac.dao.impl.RowMapper;
import com.rbac.model.Permission;

import javax.sql.DataSource;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

/**
 * SQLite 族的权限 DAO。
 *
 * 与 MySQL 族相比只有时间列的读法不同，SQL 与业务判断完全一致。
 */
public final class SqlitePermissionDao extends SqliteDaoSupport implements PermissionDao {

    /** 查询列清单，与行映射保持一致。 */
    private static final String COLUMNS = "id, parent_id, perm_code, perm_name, resource, action, override_parent, create_time";

    /** 按主键查。 */
    private static final String SQL_FIND_BY_ID = "SELECT " + COLUMNS + " FROM permissions WHERE id = ?";
    /** 按权限码查，权限判定用这条。 */
    private static final String SQL_FIND_BY_CODE = "SELECT " + COLUMNS + " FROM permissions WHERE perm_code = ?";
    /** 全量查询，按主键排序。 */
    private static final String SQL_FIND_ALL = "SELECT " + COLUMNS + " FROM permissions ORDER BY id";
    /** 按资源查，用于按模块列出权限。 */
    private static final String SQL_FIND_BY_RESOURCE = "SELECT " + COLUMNS
            + " FROM permissions WHERE resource = ? ORDER BY action";
    /** 未分配给任何角色的权限，用 LEFT JOIN 找出关联表里没有对应记录的行。 */
    private static final String SQL_FIND_UNASSIGNED = "SELECT p.id, p.parent_id, p.perm_code, p.perm_name,"
            + " p.resource, p.action, p.override_parent, p.create_time FROM permissions p"
            + " LEFT JOIN role_permissions rp ON rp.permission_id = p.id"
            + " WHERE rp.permission_id IS NULL ORDER BY p.id";
    /** 新增权限，三个标识列必须自洽。 */
    private static final String SQL_INSERT = "INSERT INTO permissions (parent_id, perm_code, perm_name,"
            + " resource, action, override_parent, create_time) VALUES (?, ?, ?, ?, ?, ?, ?)";
    /** 只改显示名，权限标识与两个维度不可变。 */
    private static final String SQL_UPDATE = "UPDATE permissions SET perm_name = ? WHERE id = ?";
    /** 单独改父子关系，用于节点移动。 */
    private static final String SQL_UPDATE_PARENT = "UPDATE permissions SET parent_id = ? WHERE id = ?";
    /** 删除权限，已分配的记录随外键级联删除。 */
    private static final String SQL_DELETE = "DELETE FROM permissions WHERE id = ?";

    private static final RowMapper<Permission> MAPPER = SqlitePermissionDao::mapPermission;

    /** 注入本族数据源，三个 DAO 共用同一个池。 */
    public SqlitePermissionDao(DataSource dataSource) {
        super(dataSource);
    }

    /** 按主键查权限。 */
    @Override
    public Permission findById(long id) {
        return executor.queryOne(SQL_FIND_BY_ID, MAPPER, id);
    }

    /** 按权限码查，权限判定用这条。 */
    @Override
    public Permission findByPermCode(String permCode) {
        return executor.queryOne(SQL_FIND_BY_CODE, MAPPER, permCode);
    }

    /** 查询全部权限，按主键升序。 */
    @Override
    public List<Permission> findAll() {
        return executor.queryList(SQL_FIND_ALL, MAPPER);
    }

    /** 按资源类型查，用于按模块列出权限。 */
    @Override
    public List<Permission> findByResource(String resource) {
        return executor.queryList(SQL_FIND_BY_RESOURCE, MAPPER, resource);
    }

    /** 查尚未分配给任何角色的权限。 */
    @Override
    public List<Permission> findUnassigned() {
        return executor.queryList(SQL_FIND_UNASSIGNED, MAPPER);
    }

    /** 新增权限，三个标识列必须自洽。 */
    @Override
    public long insert(Permission permission) {
        LocalDateTime createTime = permission.getCreateTime() != null
                ? permission.getCreateTime().withNano(0)
                : LocalDateTime.now().withNano(0);
        permission.setCreateTime(createTime);
        long id = executor.insert(SQL_INSERT, permission.getParentId(), permission.getPermCode(),
                permission.getPermName(), permission.getResource(), permission.getAction(),
                permission.isOverrideParent() ? 1 : 0, createTime);
        permission.setId(id);
        return id;
    }

    /** 只更新显示名。 */
    @Override
    public boolean update(Permission permission) {
        return executor.update(SQL_UPDATE, permission.getPermName(), permission.getId()) > 0;
    }

    /** 删除权限，已分配的记录随外键级联删除。 */
    @Override
    public boolean deleteById(long id) {
        return executor.update(SQL_DELETE, id) > 0;
    }

    /** 只更新父节点。传 null 表示把这个节点提升为根。 */
    @Override
    public boolean updateParent(long id, Long parentId) {
        return executor.update(SQL_UPDATE_PARENT, parentId, id) > 0;
    }

    /** 权限行转实体，时间列交给 readTime 解析。 */
    private static Permission mapPermission(ResultSet resultSet) throws SQLException {
        Permission permission = new Permission();
        permission.setId(resultSet.getLong("id"));
        // parent_id 允许为空。sqlite-jdbc 的 getObject(col, Long.class) 遇到 NULL 会直接抛
        // “Bad value for type Long”，所以先按 long 读，再用 wasNull 判断刚才那一列是不是空。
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
}

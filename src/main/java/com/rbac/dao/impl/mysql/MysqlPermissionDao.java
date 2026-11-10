package com.rbac.dao.impl.mysql;

import com.rbac.dao.PermissionDao;
import com.rbac.dao.impl.RowMapper;
import com.rbac.model.Permission;

import javax.sql.DataSource;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;

/**
 * MySQL 族的权限 DAO。
 *
 * 权限是 RBAC 的叶子节点：它不再往下挂东西，只被角色引用。
 * 一条权限由“对哪个资源、做哪种动作”两维确定，perm_code 是对外的读法（如 user:add）。
 */
public final class MysqlPermissionDao extends MysqlDaoSupport implements PermissionDao {

    /** 查询列清单，与行映射保持一致。 */
    private static final String COLUMNS = "id, parent_id, perm_code, perm_name, resource, action, override_parent, create_time";

    /** 按主键查。 */
    private static final String SQL_FIND_BY_ID = "SELECT " + COLUMNS + " FROM permissions WHERE id = ?";
    /** 按权限码查，这是权限判定最常用的等值查询，走 uk_permissions_perm_code 唯一索引。 */
    private static final String SQL_FIND_BY_CODE = "SELECT " + COLUMNS + " FROM permissions WHERE perm_code = ?";
    /** 全量查询，按主键排序。 */
    private static final String SQL_FIND_ALL = "SELECT " + COLUMNS + " FROM permissions ORDER BY id";
    /** 按资源查，用于“用户模块有哪些权限”这类界面，走 (resource, action) 唯一索引的最左前缀。 */
    private static final String SQL_FIND_BY_RESOURCE = "SELECT " + COLUMNS
            + " FROM permissions WHERE resource = ? ORDER BY action";
    /** 未分配给任何角色的权限：这是合法状态，必须用 LEFT JOIN 才查得出来。 */
    private static final String SQL_FIND_UNASSIGNED = "SELECT p.id, p.parent_id, p.perm_code, p.perm_name,"
            + " p.resource, p.action, p.override_parent, p.create_time FROM permissions p"
            + " LEFT JOIN role_permissions rp ON rp.permission_id = p.id"
            + " WHERE rp.permission_id IS NULL ORDER BY p.id";
    /** 新增权限。perm_code 与 resource/action 之间存在冗余，插入时必须保证三者自洽。 */
    private static final String SQL_INSERT = "INSERT INTO permissions (parent_id, perm_code, perm_name,"
            + " resource, action, override_parent, create_time) VALUES (?, ?, ?, ?, ?, ?, ?)";
    /** 只允许改显示名：perm_code 是权限判定的权威标识，resource/action 是它的两个维度，三者一旦生成即不可变。 */
    private static final String SQL_UPDATE = "UPDATE permissions SET perm_name = ? WHERE id = ?";
    /** 单独改父子关系，用于节点的移动。与改名分开，避免一次误传把父节点清空。 */
    private static final String SQL_UPDATE_PARENT = "UPDATE permissions SET parent_id = ? WHERE id = ?";
    /** 删除权限。已分配的记录由外键级联删除，这也是这个操作要谨慎的原因。 */
    private static final String SQL_DELETE = "DELETE FROM permissions WHERE id = ?";

    private static final RowMapper<Permission> MAPPER = MysqlPermissionDao::mapPermission;

    /** 注入本族数据源，三个 DAO 共用同一个池。 */
    public MysqlPermissionDao(DataSource dataSource) {
        super(dataSource);
    }

    /** 按主键查权限。 */
    @Override
    public Permission findById(long id) {
        return executor.queryOne(SQL_FIND_BY_ID, MAPPER, id);
    }

    /** 按权限码查，权限判定时的等值查询走这条。 */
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

    /** 查尚未分配给任何角色的权限，说明“未分配”是合法状态。 */
    @Override
    public List<Permission> findUnassigned() {
        return executor.queryList(SQL_FIND_UNASSIGNED, MAPPER);
    }

    /** 新增权限。perm_code 与 resource/action 必须自洽，否则权限表会出现两个互相矛盾的答案。 */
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

    /** 只更新显示名，权限标识与其两个维度不可变。 */
    @Override
    public boolean update(Permission permission) {
        return executor.update(SQL_UPDATE, permission.getPermName(), permission.getId()) > 0;
    }

    /** 只更新父节点。传 null 表示把这个节点提升为根。 */
    @Override
    public boolean updateParent(long id, Long parentId) {
        return executor.update(SQL_UPDATE_PARENT, parentId, id) > 0;
    }

    /** 删除权限，已分配的记录随外键级联删除。 */
    @Override
    public boolean deleteById(long id) {
        return executor.update(SQL_DELETE, id) > 0;
    }

    /** 权限行转实体。parent_id 允许为空，用 wasNull 判断，不依赖驱动对 NULL 的类型转换。 */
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
}

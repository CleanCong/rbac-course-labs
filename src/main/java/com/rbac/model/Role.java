package com.rbac.model;

import java.time.LocalDateTime;

/**
 * 角色实体，对应数据库表 roles。
 *
 * 角色是权限的集合，也是授权时真正被分配的对象：
 * 使用者不直接持有权限，而是通过角色间接获得，这样调整权限时只需要改角色。
 */
public class Role {

    /** 主键。未持久化时为 null。 */
    private Long id;

    /** 角色名，全局唯一（uk_roles_role_name）。 */
    private String roleName;

    /** 角色说明，可为空。 */
    private String description;

    /** 创建时间，对应列 create_time。 */
    private LocalDateTime createTime;

    /** 无参构造器，供 DAO 逐字段填充。 */
    public Role() {
    }

    /** 新建角色：id 与 createTime 由持久化层生成，因此不在参数中。 */
    public Role(String roleName, String description) {
        this.roleName = roleName;
        this.description = description;
    }

    /** 取主键。 */
    public Long getId() {
        return id;
    }

    /** 设置主键，由 DAO 插入后回填。 */
    public void setId(Long id) {
        this.id = id;
    }

    /** 取角色名，如 ADMIN、OPERATOR。 */
    public String getRoleName() {
        return roleName;
    }

    /** 设置角色名。角色名唯一，改名要防止撞名。 */
    public void setRoleName(String roleName) {
        this.roleName = roleName;
    }

    /** 取角色说明，可为空。 */
    public String getDescription() {
        return description;
    }

    /** 设置角色说明。 */
    public void setDescription(String description) {
        this.description = description;
    }

    /** 取创建时间。 */
    public LocalDateTime getCreateTime() {
        return createTime;
    }

    /** 设置创建时间。 */
    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    /** 主键是否已赋值，可用于判断该调 insert 还是 update。 */
    public boolean isPersisted() {
        return id != null;
    }

    /** 诊断输出。角色无敏感字段，可完整打印。 */
    @Override
    public String toString() {
        return "Role{id=" + id
                + ", roleName='" + roleName + '\''
                + ", description='" + description + '\''
                + ", createTime=" + createTime
                + '}';
    }

    /** 基于主键判等；只有双方都已持久化（id 非空）才可能相等。 */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Role)) {
            return false;
        }
        Role other = (Role) o;
        return id != null && id.equals(other.id);
    }

    /** 与 equals 保持一致：未持久化的对象统一返回 0。 */
    @Override
    public int hashCode() {
        return id == null ? 0 : id.hashCode();
    }
}

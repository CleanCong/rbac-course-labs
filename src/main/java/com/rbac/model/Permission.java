package com.rbac.model;

import java.time.LocalDateTime;

/**
 * 权限实体，对应数据库表 permissions。
 *
 * 一条权限由“对哪个资源、做哪种动作”两个维度确定，perm_code 是它的对外读法。
 * 三者之间是冗余关系，因此只允许修改显示名称，标识与维度生成后不再变动。
 */
public class Permission {

    /** 主键。未持久化时为 null。 */
    private Long id;

    /**
     * 父权限主键。null 表示这是根节点。
     *
     * 有了这一列，权限才是一棵树而不是一张平铺的表：user 的 parent_id 指向 system，
     * user:add 的 parent_id 指向 user。组合模式建树时只需按这个字段挂载，
     * 不需要再从 perm_code 的冒号里猜层级。
     */
    private Long parentId;

    /** 权限码，形如 user:add。权威值以本列为准，不从 resource/action 临时拼接。 */
    private String permCode;

    /** 权限显示名，不参与权限判定。 */
    private String permName;

    /** 资源类型，如 user / role / perm。是"类型"而非某条数据。 */
    private String resource;

    /** 业务动作，如 read / add / assign。取值来自用例，不是 CRUD 映射。 */
    private String action;

    /**
     * 是否切断父级授权下传。
     *
     * 标为 true 的节点不再接收从祖先传来的授权，它自己的子树也一并收不到。
     * 注意它只影响"继承"这一条路径，不等于"明确禁止"：如果角色直接授予了这个节点本身，
     * 它照样生效。要表达禁止需要另一套语义，这一列不承担那个职责。
     */
    private boolean overrideParent;

    /** 创建时间，对应列 create_time。 */
    private LocalDateTime createTime;

    /** 无参构造器，供 DAO 逐字段填充。 */
    public Permission() {
    }

    /** 新建权限：三者需同时给出，一致性由调用方保证。用于没有父节点的根权限。 */
    public Permission(String permCode, String permName, String resource, String action) {
        this.permCode = permCode;
        this.permName = permName;
        this.resource = resource;
        this.action = action;
    }

    /** 新建带父节点的权限。树上的节点用这个构造，根节点用上面那个。 */
    public Permission(String permCode, String permName, String resource, String action, Long parentId) {
        this(permCode, permName, resource, action);
        this.parentId = parentId;
    }

    /** 取主键。 */
    public Long getId() {
        return id;
    }

    /** 设置主键，由 DAO 插入后回填。 */
    public void setId(Long id) {
        this.id = id;
    }

    /** 取父权限主键，null 表示根节点。 */
    public Long getParentId() {
        return parentId;
    }

    /** 设置父权限主键。改成 null 等于把这个节点提升为根。 */
    public void setParentId(Long parentId) {
        this.parentId = parentId;
    }

    /** 是否为根节点。建树时用它挑出起点，省得到处写 parentId == null。 */
    public boolean isRoot() {
        return parentId == null;
    }

    /** 取权限码，权限判定对外只认这个值。 */
    public String getPermCode() {
        return permCode;
    }

    /** 设置权限码。它必须与资源、动作保持一致。 */
    public void setPermCode(String permCode) {
        this.permCode = permCode;
    }

    /** 取权限的显示名称，给人看，不参与判定。 */
    public String getPermName() {
        return permName;
    }

    /** 设置显示名称，这是唯一允许修改的字段。 */
    public void setPermName(String permName) {
        this.permName = permName;
    }

    /** 取资源类型，如 user、role、permission。 */
    public String getResource() {
        return resource;
    }

    /** 设置资源类型。 */
    public void setResource(String resource) {
        this.resource = resource;
    }

    /** 取动作，如 add、read、update、delete、assign。 */
    public String getAction() {
        return action;
    }

    /** 设置动作。 */
    public void setAction(String action) {
        this.action = action;
    }

    /**
     * 是否为叶子节点。
     *
     * 判据是 action 是否等于 *。组节点没有具体动作，建表时统一填这个占位符，
     * 所以这一列同时承担了"节点类型"的职责，不需要再加一个 type 字段。
     */
    public boolean isLeaf() {
        return !"*".equals(action);
    }

    /** 是否切断父级授权下传。 */
    public boolean isOverrideParent() {
        return overrideParent;
    }

    /** 设置是否切断父级授权下传。 */
    public void setOverrideParent(boolean overrideParent) {
        this.overrideParent = overrideParent;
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

    /** 诊断输出。 */
    @Override
    public String toString() {
        return "Permission{id=" + id
                + ", parentId=" + parentId
                + ", permCode='" + permCode + '\''
                + ", permName='" + permName + '\''
                + ", resource='" + resource + '\''
                + ", action='" + action + '\''
                + ", overrideParent=" + overrideParent
                + ", createTime=" + createTime
                + '}';
    }

    /** 基于主键判等；只有双方都已持久化（id 非空）才可能相等。 */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof Permission)) {
            return false;
        }
        Permission other = (Permission) o;
        return id != null && id.equals(other.id);
    }

    /** 与 equals 保持一致：未持久化的对象统一返回 0。 */
    @Override
    public int hashCode() {
        return id == null ? 0 : id.hashCode();
    }
}

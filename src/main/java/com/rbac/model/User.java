package com.rbac.model;

import java.time.LocalDateTime;

/**
 * 用户实体，对应数据库表 users。
 *
 * 列名是下划线风格，字段是驼峰风格，这个转换只在 DAO 的行映射里做一次。
 * 实体本身不持有角色集合：查用户时要不要顺带查角色属于加载策略，
 * 那是 DAO 的变化原因，不该由实体承担。
 */
public class User {

    /** 主键。未持久化时为 null。 */
    private Long id;

    /** 登录名，全局唯一（uk_users_username）。 */
    private String username;

    /** 密码哈希，对应列 password_hash。永远不存明文。 */
    private String passwordHash;

    /** 邮箱，全局唯一（uk_users_email）。 */
    private String email;

    /** 账号状态，对应列 status。 */
    private UserStatus status;

    /** 创建时间，对应列 create_time。 */
    private LocalDateTime createTime;

    /** 无参构造器，供 DAO 先建空对象再逐字段填充。 */
    public User() {
    }

    /** 新建用户：id 与 createTime 由持久化层生成，因此不在参数中。 */
    public User(String username, String passwordHash, String email, UserStatus status) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.email = email;
        this.status = status;
    }

    /** 取主键。未持久化时为 null。 */
    public Long getId() {
        return id;
    }

    /** 设置主键，由 DAO 在插入后回填，业务代码不应手工设置。 */
    public void setId(Long id) {
        this.id = id;
    }

    /** 取登录名。 */
    public String getUsername() {
        return username;
    }

    /** 设置登录名。改名要留意唯一约束，撞名会抛唯一冲突。 */
    public void setUsername(String username) {
        this.username = username;
    }

    /** 取密码哈希。这里拿到的是 BCrypt 结果，不是明文。 */
    public String getPasswordHash() {
        return passwordHash;
    }

    /** 设置密码哈希，调用方负责先用 BCrypt 生成。 */
    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    /** 取邮箱。 */
    public String getEmail() {
        return email;
    }

    /** 设置邮箱。邮箱有唯一约束且不允许空串。 */
    public void setEmail(String email) {
        this.email = email;
    }

    /** 取账号状态，返回枚举而不是 0/1 的数字。 */
    public UserStatus getStatus() {
        return status;
    }

    /** 设置账号状态。 */
    public void setStatus(UserStatus status) {
        this.status = status;
    }

    /** 取创建时间，由应用层生成，不含时区信息。 */
    public LocalDateTime getCreateTime() {
        return createTime;
    }

    /** 设置创建时间，DAO 插入时会把它截断到秒。 */
    public void setCreateTime(LocalDateTime createTime) {
        this.createTime = createTime;
    }

    /** 主键是否已赋值，可用于判断该调 insert 还是 update。 */
    public boolean isPersisted() {
        return id != null;
    }

    /** 遮蔽 passwordHash，避免哈希随日志外泄。 */
    @Override
    public String toString() {
        return "User{id=" + id
                + ", username='" + username + '\''
                + ", email='" + email + '\''
                + ", status=" + status
                + ", createTime=" + createTime
                + ", passwordHash=***}";
    }

    /** 基于主键判等；只有双方都已持久化（id 非空）才可能相等。 */
    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof User)) {
            return false;
        }
        User other = (User) o;
        return id != null && id.equals(other.id);
    }

    /** 与 equals 保持一致：未持久化的对象统一返回 0。 */
    @Override
    public int hashCode() {
        return id == null ? 0 : id.hashCode();
    }
}

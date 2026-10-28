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

    /**
     * 明文口令，只在注册与改密时临时携带，不落库。
     *
     * 单独一个字段而不是复用 passwordHash，是为了让“这一串到底是明文还是哈希”不靠猜：
     * 业务层加密之后会把它置空，DAO 只认 passwordHash。如果混用同一个字段，
     * 一旦某条路径漏了加密，库里就会出现明文，而这种错误从类型上看不出来。
     */
    private String plainPassword;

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

    /**
     * 构造一个待注册的用户，第二个参数是明文口令。
     *
     * 用静态工厂而不是再加一个三参构造器，是因为三参构造器的第二参如果叫明文，
     * 和上面那个四参构造器的第二参（哈希）在语义上正好相反，写代码时很容易传错，
     * 而编译器完全看不出问题。名字里带 forRegistration，调用处一眼就能分辨。
     */
    public static User forRegistration(String username, String plainPassword, String email) {
        User user = new User();
        user.username = username;
        user.plainPassword = plainPassword;
        user.email = email;
        user.status = UserStatus.ENABLED;
        return user;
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

    /** 取明文口令。只有注册与改密流程会用到，取完之后应当立刻加密并置空。 */
    public String getPlainPassword() {
        return plainPassword;
    }

    /** 设置明文口令。业务层完成加密后必须调用 setPlainPassword(null) 清掉它。 */
    public void setPlainPassword(String plainPassword) {
        this.plainPassword = plainPassword;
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

    /** 账号当前是否可登录。业务层判断时用这个，而不是比较枚举值。 */
    public boolean isEnabled() {
        return status == UserStatus.ENABLED;
    }

    /** 遮蔽口令相关字段，避免明文或哈希随日志外泄。 */
    @Override
    public String toString() {
        return "User{id=" + id
                + ", username='" + username + '\''
                + ", email='" + email + '\''
                + ", status=" + status
                + ", createTime=" + createTime
                + ", passwordHash=***"
                + ", plainPassword=***}";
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

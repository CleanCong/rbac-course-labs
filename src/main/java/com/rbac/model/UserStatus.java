package com.rbac.model;

/**
 * 用户账号状态，对应 users.status 列的取值域。
 *
 * 用枚举而不是 int，是为了让“0 和 1 分别代表什么”只在这里定义一次：
 * 业务代码里出现裸数字，过一段时间就没人记得它的含义，也无法阻止 99 这种值被写进库里。
 */
public enum UserStatus {

    /** 禁用：账号存在但不可登录。数据库值 0。 */
    DISABLED(0, "禁用"),

    /** 启用：账号可正常登录。数据库值 1，也是建表时的默认值。 */
    ENABLED(1, "启用");

    /** 与 users.status 列对应的持久化值，枚举与数据库之间的唯一契约。 */
    private final int code;

    /** 便于日志与界面展示的说明，不参与持久化。 */
    private final String label;

    UserStatus(int code, String label) {
        this.code = code;
        this.label = label;
    }

    /** 取持久化值，写库时用它，不写枚举名。 */
    public int getCode() {
        return code;
    }

    /** 取中文说明，用于日志和界面展示。 */
    public String getLabel() {
        return label;
    }

    /**
     * 把数据库读出的整数还原为枚举。
     *
     * 未知值直接抛 IllegalArgumentException，不做静默兜底：
     * 读到未知状态说明库里有应用不认识的数据，属数据完整性问题，
     * 由 DAO 捕获后包装成统一异常抛出。
     */
    public static UserStatus fromCode(int code) {
        for (UserStatus status : values()) {
            if (status.code == code) {
                return status;
            }
        }
        throw new IllegalArgumentException("未知的用户状态值: " + code + "，取值域应为 0 或 1");
    }
}

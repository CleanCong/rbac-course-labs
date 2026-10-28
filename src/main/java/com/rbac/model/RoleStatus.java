package com.rbac.model;

/**
 * 角色状态，对应 roles.status 列的取值域。
 *
 * 和 UserStatus 的取值一样，但单独建一个枚举而不是复用：
 * 用户被禁用是“这个人不能登录”，角色被禁用是“这个角色不再生效”，
 * 语义不同，将来一边扩展（比如角色加“冻结”）时也不会牵连另一边。
 */
public enum RoleStatus {

    /** 禁用：角色仍存在，但不再参与授权计算。数据库值 0。 */
    DISABLED(0, "禁用"),

    /** 启用：角色正常生效。数据库值 1，也是建表时的默认值。 */
    ENABLED(1, "启用");

    /** 与 roles.status 列对应的持久化值。 */
    private final int code;

    /** 便于日志与界面展示的说明，不参与持久化。 */
    private final String label;

    RoleStatus(int code, String label) {
        this.code = code;
        this.label = label;
    }

    /** 取持久化值，写库时用它。 */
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
     * 读到未知值直接抛异常，不做静默兜底：库里有应用不认识的状态，
     * 说明数据被绕过约束改过，应当在映射阶段就暴露出来。
     */
    public static RoleStatus fromCode(int code) {
        for (RoleStatus status : values()) {
            if (status.code == code) {
                return status;
            }
        }
        throw new IllegalArgumentException("未知的角色状态值: " + code + "，取值域应为 0 或 1");
    }
}

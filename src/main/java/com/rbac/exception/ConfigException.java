package com.rbac.exception;

/**
 * 配置错误：缺项、格式不对、类名无法实例化。
 * 与 PersistenceException 分开，因为它的处理时机是启动阶段，应当一发现就立刻终止。
 *
 * 它不属于数据访问异常，因此直接继承 RuntimeException，不挂在 PersistenceException 之下。
 */
public class ConfigException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    /** 配置缺失、类名拼错、族名对不上，都在装配阶段抛这一个。 */
    public ConfigException(String message) {
        super(message);
    }

    /** 带原因的配置异常，用于反射失败这类需要追溯的场景。 */
    public ConfigException(String message, Throwable cause) {
        super(message, cause);
    }
}

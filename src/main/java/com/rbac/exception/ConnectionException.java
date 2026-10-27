package com.rbac.exception;

/**
 * 连接层面的失败：池里借不到连接、等待超时、数据库服务不可达、账号密码错误。
 *
 * 与其他异常的区别在于“SQL 还没开始执行”，所以它更多属于环境与配置问题，
 * 重试有时有效（比如等连接归还），改代码基本无用。
 */
public class ConnectionException extends PersistenceException {

    private static final long serialVersionUID = 1L;

    /** 连接建立、借出超时、连接失效都归到这里，上层据此知道该检查网络或配置。 */
    public ConnectionException(String message) {
        super(message);
    }

    /** 带原因的连接异常，保留驱动的原始报错。 */
    public ConnectionException(String message, Throwable cause) {
        super(message, cause);
    }
}

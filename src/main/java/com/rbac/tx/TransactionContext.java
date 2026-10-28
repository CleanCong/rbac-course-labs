package com.rbac.tx;

import java.sql.Connection;

/**
 * 事务上下文：把“当前线程正在使用的连接”绑在 ThreadLocal 上。
 *
 * 这里是整个事务方案的关键。DAO 方法不知道自己是被单独调用还是被包在一个事务里，
 * 它只问一句“当前线程有没有绑定连接”，有就复用，没有就自己借一个。
 * 这样一来，六个 DAO 实现一行都不用改，事务却能跨多个 DAO 生效。
 *
 * 之所以用 ThreadLocal 而不是把连接当参数一路传下去：业务方法签名里一旦出现 Connection，
 * 业务层就绑死了 JDBC，换持久化方式要改所有接口，这正是分层想避免的。
 * 代价是连接的生命周期变成了隐式的，所以 bind 与 unbind 只在 TransactionTemplate 里成对调用，
 * 其他地方一律不碰。
 */
public final class TransactionContext {

    /** 当前线程绑定的连接。未开事务时为 null。 */
    private static final ThreadLocal<Connection> CURRENT = new ThreadLocal<>();

    /** 工具类，不需要实例。 */
    private TransactionContext() {
    }

    /**
     * 取当前线程绑定的连接，没有则返回 null。
     *
     * 只给 DAO 执行器用。业务层不要调用它：拿到连接就意味着要自己管提交与回滚，
     * 那正是 TransactionTemplate 要收口的事情。
     */
    public static Connection current() {
        return CURRENT.get();
    }

    /** 当前线程是否处在事务中，调试与测试时用来确认事务真的开了。 */
    public static boolean inTransaction() {
        return CURRENT.get() != null;
    }

    /** 绑定连接。只在 TransactionTemplate 开启事务时调用。 */
    static void bind(Connection connection) {
        CURRENT.set(connection);
    }

    /** 解除绑定。必须放在 finally 里，否则线程复用时会把旧连接带给下一个请求。 */
    static void unbind() {
        CURRENT.remove();
    }
}

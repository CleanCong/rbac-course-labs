package com.rbac.service.support;

import java.util.function.Supplier;

/**
 * 当前操作人的线程上下文。
 *
 * 为什么用 ThreadLocal：操作人对业务方法来说是环境，不是参数。Web 应用里由过滤器
 * 在请求开始时从 session 或 token 里取出用户，set 进来；请求结束时 clear。
 * 业务方法只管取，不用给每个方法都加一个 operatorId 参数。
 *
 * 三个必须遵守的规则：
 * 一是只在请求边界设置，不能登录时设一次就指望后面的请求还能取到——线程不是同一条；
 * 二是 finally 里必须 clear，线程池会复用线程，不清会把上一个用户带给下一个请求；
 * 三是异步任务不能直接读它，ThreadLocal 不会跟到工作线程，事件里要提前装好操作人。
 */
public final class OperatorContext {

    /** 当前线程的操作人。没有设置时为 null。 */
    private static final ThreadLocal<Operator> CURRENT = new ThreadLocal<>();

    /** 工具类，不需要实例。 */
    private OperatorContext() {
    }

    /** 设置当前操作人。 */
    public static void set(Operator operator) {
        if (operator == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(operator);
        }
    }

    /** 按主键与名称设置当前操作人。 */
    public static void set(Long id, String name) {
        CURRENT.set(new Operator(id, name));
    }

    /** 取当前操作人，没有设置时返回 null。 */
    public static Operator current() {
        return CURRENT.get();
    }

    /** 取当前操作人，没有设置时返回 system，省去调用处反复判空。 */
    public static Operator currentOrSystem() {
        Operator operator = CURRENT.get();
        return operator == null ? Operator.system() : operator;
    }

    /** 清除当前操作人。必须放在 finally 里。 */
    public static void clear() {
        CURRENT.remove();
    }

    /**
     * 以指定操作人执行一段逻辑，结束后恢复原来的值。
     *
     * 恢复而不是直接 clear，是为了支持嵌套调用：内层跑完不能把外层的操作人弄丢。
     */
    public static <T> T runAs(Operator operator, Supplier<T> action) {
        Operator previous = CURRENT.get();
        set(operator);
        try {
            return action.get();
        } finally {
            set(previous);
        }
    }

    /** 无返回值的 runAs。 */
    public static void runAs(Operator operator, Runnable action) {
        runAs(operator, () -> {
            action.run();
            return null;
        });
    }
}

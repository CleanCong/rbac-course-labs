package com.rbac.tx;

import com.rbac.exception.ConnectionException;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 编程式事务模板：开事务、执行、提交或回滚、清理。
 *
 * 手册要求的正是编程式事务这一个选项（另一个是 Spring 的声明式事务，本项目没有引入 Spring）。
 * 写成模板而不是在每个业务方法里重复 try-commit-catch-rollback，是因为那段代码一旦抄错一处，
 * 后果是“看起来提交了其实没提交”，而这种错误在测试里往往不报错，只在数据不一致时才被发现。
 *
 * 使用方式：
 * <pre>
 *   transactionTemplate.run(() -> {
 *       userDao.deleteRolesByUserId(userId);
 *       for (Long roleId : roleIds) {
 *           userDao.assignRole(userId, roleId);
 *       }
 *   });
 * </pre>
 * 块内所有 DAO 调用走的是同一个连接，任何一行抛异常都会整体回滚。
 */
public final class TransactionTemplate {

    private static final Logger LOG = Logger.getLogger(TransactionTemplate.class.getName());

    /** 本族的数据源，事务里的那个连接就是从它借的。 */
    private final DataSource dataSource;

    /** 注入本族数据源。与工厂一样，模板不认识具体数据库，只知道从哪借连接。 */
    public TransactionTemplate(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    /**
     * 在事务中执行并返回结果。
     *
     * 提交放在 action 之后、清理之前：只有 action 正常返回才提交，
     * 抛异常时走 catch 分支回滚，两种结局互斥。
     */
    public <T> T execute(Supplier<T> action) {
        Connection connection = null;
        boolean originalAutoCommit = true;
        try {
            connection = dataSource.getConnection();
            originalAutoCommit = connection.getAutoCommit();
            // 必须先关自动提交再绑定，否则块内的第一条 SQL 就已经落库了，后面的回滚救不回来
            connection.setAutoCommit(false);
            TransactionContext.bind(connection);

            T result = action.get();
            connection.commit();
            return result;
        } catch (SQLException e) {
            rollback(connection);
            throw new ConnectionException("事务执行失败：" + e.getMessage(), e);
        } catch (RuntimeException e) {
            // 业务异常与持久化异常都从这里走，原样抛给上层，只在中间补一次回滚
            rollback(connection);
            throw e;
        } finally {
            TransactionContext.unbind();
            restoreAndRelease(connection, originalAutoCommit);
        }
    }

    /** 无返回值的事务，分配类操作大多是这个形态。 */
    public void run(Runnable action) {
        execute(() -> {
            action.run();
            return null;
        });
    }

    /** 回滚失败只能记日志：此时原始异常更重要，不能让它被回滚异常顶掉。 */
    private static void rollback(Connection connection) {
        if (connection == null) {
            return;
        }
        try {
            connection.rollback();
        } catch (SQLException e) {
            LOG.log(Level.WARNING, "事务回滚失败，连接可能已失效", e);
        }
    }

    /**
     * 恢复自动提交并归还连接。
     *
     * 连接池的 release 本身会做一次重置，这里仍然显式恢复：
     * 一是不依赖池的实现细节，将来换成第三方池也不会出问题；
     * 二是 autoCommit 若停在 false，下一个借到这条连接的人会莫名处在事务里。
     */
    private static void restoreAndRelease(Connection connection, boolean originalAutoCommit) {
        if (connection == null) {
            return;
        }
        try {
            connection.setAutoCommit(originalAutoCommit);
        } catch (SQLException e) {
            LOG.log(Level.FINE, "恢复自动提交失败，连接将由池在归还时重置", e);
        }
        try {
            connection.close();
        } catch (SQLException e) {
            LOG.log(Level.FINE, "归还连接失败", e);
        }
    }
}

package com.rbac.ds;

import com.rbac.exception.ConnectionException;

import javax.sql.DataSource;
import java.io.PrintWriter;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Statement;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.ReentrantLock;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 简易连接池。每族一个实例，由 DataSourceManager 持有，外部通过 DataSource 接口使用。
 *
 * 池要解决的事情只有四件：借、还、上限、回收。
 * 借：空闲队列里有就直接拿，没有且未到上限就新建，到达上限就等待；
 * 还：把连接恢复成干净状态放回队列，而不是真的关闭物理连接；
 * 上限：物理连接总数不超过配置值，超过即等待或超时；
 * 回收：池关闭时关闭空闲连接，借出中的连接在归还那一刻关闭。
 *
 * 之所以自己写而不用现成的池，是因为本实验要考察连接借还的控制逻辑，
 * 用第三方池会把这段逻辑整个藏起来，答辩时没有可展示的东西。
 */
public final class SimpleConnectionPool implements DataSource, AutoCloseable {

    private static final Logger LOG = Logger.getLogger(SimpleConnectionPool.class.getName());

    private final DataSourceConfig config;

    /** 保护空闲队列与计数器的锁。池内部状态都是多线程共享的，必须串行访问。 */
    private final ReentrantLock lock = new ReentrantLock();
    /** 有连接被归还或名额被释放时唤醒等待者，避免借不到连接的线程空转。 */
    private final Condition available = lock.newCondition();

    /** 空闲连接。采用后进先出，刚归还的连接优先被复用，空闲太久被操作系统回收的概率更低。 */
    private final Deque<Connection> idle = new ArrayDeque<>();

    /** 已创建的物理连接总数，包含借出中、空闲、以及已预留但还在创建中的名额。 */
    private int created;

    /** 关闭标记。置位之后不再借出连接，归还的连接直接物理关闭。 */
    private boolean closed;

    /**
     * 建池只建一条探针连接，不预建满。
     * 探针连接的作用是让配置错误在启动阶段就暴露，而不是等到第一次查询才报错；
     * 不预建满则是避免启动被几十条连接的握手拖慢，大部分连接长时间空闲也是浪费。
     */
    public SimpleConnectionPool(DataSourceConfig config) {
        this.config = config;
        Connection probe = createPhysical();
        lock.lock();
        try {
            idle.addFirst(probe);
            created++;
        } finally {
            lock.unlock();
        }
        LOG.info("连接池就绪：" + config.getFamily() + "，上限 " + config.getMaxSize() + "，借出超时 "
                + config.getBorrowTimeoutMillis() + "ms");
    }

    /**
     * 建立一条物理连接，并在连接建立后执行该族的初始化语句。
     * 初始化语句必须放在这里而不是脚本里：外键开关这类设置只对单次连接有效，
     * 脚本执行完连接就关了，之后新开的连接仍然是默认状态。
     */
    private Connection createPhysical() {
        Connection raw = null;
        try {
            raw = DriverManager.getConnection(config.getUrl(), config.getUsername(), config.getPassword());
            if (!config.getInitSql().isEmpty()) {
                try (Statement statement = raw.createStatement()) {
                    statement.execute(config.getInitSql());
                }
            }
            LOG.fine("新建物理连接：" + config.getFamily() + "，累计 " + created);
            return raw;
        } catch (SQLException e) {
            closeQuietly(raw);
            // 控制台只留一行原因，完整堆栈放到 FINE 级别。
            // 连不上数据库多半是环境没准备好，把几十行驱动堆栈糊在屏幕上，
            // 反而会把"该换哪个族、该改哪一行"这类真正有用的提示顶掉。
            LOG.severe("建立物理连接失败：" + config.describe() + "，原因：" + firstLine(e.getMessage()));
            LOG.log(Level.FINE, "连接失败的完整堆栈", e);
            throw new ConnectionException("建立物理连接失败：" + config.describe(), e);
        }
    }

    /**
     * 借一条连接，返回的代理对象在 close() 时归还。
     * 借出前做一次有效性校验，因为连接可能在池里放久了被服务端或网络断掉；
     * 校验不通过就丢弃并换一条，连续两条都不可用才认为这一族整体不可用。
     */
    @Override
    public Connection getConnection() {
        Connection raw = take();
        try {
            if (raw.isValid(config.getValidateTimeoutSeconds())) {
                return PooledConnection.wrap(this, raw);
            }
            LOG.warning("借到的连接已失效，丢弃后重试：" + config.getFamily());
            discard(raw);
            raw = take();
            if (raw.isValid(config.getValidateTimeoutSeconds())) {
                return PooledConnection.wrap(this, raw);
            }
            discard(raw);
            throw new ConnectionException("借到的连接不可用：" + config.getFamily(), null);
        } catch (SQLException e) {
            discard(raw);
            throw new ConnectionException("校验连接失败：" + config.getFamily(), e);
        }
    }

    /**
     * 取一条原始连接：先拿空闲的，没有就在上限内新建，达到上限则等待到超时。
     *
     * 这里用 while 循环而不是 if，是因为等待被唤醒后条件可能又不成立了，
     * 单个线程醒来时连接可能已经被别的线程拿走。
     */
    private Connection take() {
        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(config.getBorrowTimeoutMillis());
        lock.lock();
        try {
            while (true) {
                if (closed) {
                    throw new ConnectionException("连接池已关闭：" + config.getFamily(), null);
                }
                Connection pooled = idle.pollFirst();
                if (pooled != null) {
                    return pooled;
                }
                if (created < config.getMaxSize()) {
                    // 先占位再出锁建连接，避免并发下超建
                    created++;
                    break;
                }
                long remaining = deadline - System.nanoTime();
                if (remaining <= TimeUnit.MILLISECONDS.toNanos(1)) {
                    LOG.warning("借连接超时：" + config.getFamily() + "，上限 " + config.getMaxSize()
                            + "，空闲 " + idle.size() + "，等待 " + config.getBorrowTimeoutMillis() + "ms");
                    throw new ConnectionException("借连接超时 " + config.getBorrowTimeoutMillis()
                            + "ms：" + config.getFamily() + " 已达上限 " + config.getMaxSize()
                            + "，空闲 " + idle.size(), null);
                }
                available.awaitNanos(remaining);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ConnectionException("等待连接时被中断：" + config.getFamily(), e);
        } finally {
            lock.unlock();
        }
        // 出锁再建连接，避免一条慢连接把整个池堵住；建失败要把刚才预留的名额还回去
        try {
            return createPhysical();
        } catch (RuntimeException e) {
            lock.lock();
            try {
                created--;
                available.signal();
            } finally {
                lock.unlock();
            }
            throw e;
        }
    }

    /**
     * 归还连接。池未关闭就放回空闲队列，已关闭则真正关闭。
     * 归还前先重置状态，重置失败说明连接已经坏了，直接丢弃，不能把坏连接放回队列。
     */
    void release(Connection raw) {
        if (!reset(raw)) {
            LOG.warning("归还的连接无法重置，丢弃：" + config.getFamily());
            discard(raw);
            return;
        }
        boolean closeNow = false;
        lock.lock();
        try {
            if (closed) {
                created--;
                closeNow = true;
            } else {
                idle.addFirst(raw);
                available.signal();
            }
        } finally {
            lock.unlock();
        }
        if (closeNow) {
            closeQuietly(raw);
        }
    }

    /**
     * 把连接恢复到可复用的干净状态。
     * 重点是事务：调用方如果开了手动提交又忘了提交，下一个人借到这条连接会看到未提交的数据，
     * 所以这里统一回滚并恢复自动提交。
     */
    private boolean reset(Connection raw) {
        try {
            if (!raw.getAutoCommit()) {
                raw.rollback();
                raw.setAutoCommit(true);
            }
            return true;
        } catch (SQLException e) {
            return false;
        }
    }

    /** 丢弃一条坏连接，腾出一个名额并唤醒等待者，否则等待者会一直等到超时。 */
    private void discard(Connection raw) {
        lock.lock();
        try {
            created--;
            available.signal();
        } finally {
            lock.unlock();
        }
        closeQuietly(raw);
    }

    /** 驱动的报错信息常常夹着换行，控制台日志只取第一行，剩下的到堆栈里看。 */
    private static String firstLine(String message) {
        if (message == null || message.trim().isEmpty()) {
            return "未知原因";
        }
        int cut = message.indexOf('\n');
        return cut < 0 ? message.trim() : message.substring(0, cut).trim();
    }

    /** 关闭物理连接。关闭阶段的异常没有补救价值，吞掉以免掩盖真正的原因。 */
    private static void closeQuietly(Connection raw) {
        if (raw == null) {
            return;
        }
        try {
            raw.close();
        } catch (SQLException e) {
            LOG.log(Level.FINE, "关闭物理连接时出现异常，已忽略", e);
        }
    }

    /** 池的配置上限，供校验与演示使用。 */
    public int maxSize() {
        return config.getMaxSize();
    }

    /** 已创建的物理连接数，用于观察池是否按懒建的方式增长。 */
    public int createdCount() {
        lock.lock();
        try {
            return created;
        } finally {
            lock.unlock();
        }
    }

    /** 当前空闲连接数，用于观察归还是否生效。 */
    public int idleCount() {
        lock.lock();
        try {
            return idle.size();
        } finally {
            lock.unlock();
        }
    }

    /** 借出中的连接数，等于已创建减去空闲，包含正在创建的名额。 */
    public int activeCount() {
        lock.lock();
        try {
            return created - idle.size();
        } finally {
            lock.unlock();
        }
    }

    /** 池是否已关闭，关闭后的借用会被立刻拒绝。 */
    public boolean isClosed() {
        lock.lock();
        try {
            return closed;
        } finally {
            lock.unlock();
        }
    }

    /**
     * 关闭池。先置关闭标记让新的借用立刻失败，再把空闲连接全部关掉。
     * 借出中的连接不在这里处理：调用方可能还在用，强行关闭会让它拿到一个诡异的异常，
     * 所以这批连接留给归还逻辑，归还时发现池已关闭就顺手关掉。
     */
    @Override
    public void close() {
        List<Connection> drained = new ArrayList<>();
        lock.lock();
        try {
            if (closed) {
                return;
            }
            closed = true;
            while (!idle.isEmpty()) {
                drained.add(idle.pollFirst());
            }
            created -= drained.size();
            available.signalAll();
        } finally {
            lock.unlock();
        }
        for (Connection raw : drained) {
            closeQuietly(raw);
        }
        LOG.info("连接池已关闭：" + config.getFamily() + "，释放空闲连接 " + drained.size() + " 条");
    }

    // 以下方法是 DataSource 接口的其余部分。本实验用不到，但接口要求实现，
    // 不支持的能力直接抛异常并写清原因，比返回一个看似合理的默认值更容易排查问题。
    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        throw new SQLFeatureNotSupportedException("不支持按调用方账号借用连接，账号由该族的 DataSourceConfig 决定");
    }

    /** 日志走 java.util.logging，这里按接口要求返回 null。 */
    @Override
    public PrintWriter getLogWriter() {
        return null;
    }

    /** 不支持外部注入日志流，避免两套输出混在一起。 */
    @Override
    public void setLogWriter(PrintWriter out) {
        throw new UnsupportedOperationException("日志输出由应用自行决定");
    }

    /** 登录超时不单独设置，借连接的超时由 borrowTimeoutMillis 统一控制。 */
    @Override
    public void setLoginTimeout(int seconds) {
        throw new UnsupportedOperationException("登录超时由 borrowTimeoutMillis 控制");
    }

    /** 把借用超时换算成秒回报，让调用方看到的是一个合理的值而不是 0。 */
    @Override
    public int getLoginTimeout() {
        return (int) (config.getBorrowTimeoutMillis() / 1000);
    }

    /** 返回本包的 logger，满足 JDBC 4.1 的接口约定。 */
    @Override
    public Logger getParentLogger() {
        return Logger.getLogger("com.rbac.ds");
    }

    /** 标准包装查询，只有传入自身类型时才返回。 */
    @Override
    public <T> T unwrap(Class<T> iface) throws SQLException {
        if (iface.isInstance(this)) {
            return iface.cast(this);
        }
        throw new SQLException("不是 " + iface.getName() + " 的包装类型");
    }

    /** 与 unwrap 配套，判断是不是本类型的包装。 */
    @Override
    public boolean isWrapperFor(Class<?> iface) {
        return iface.isInstance(this);
    }

    /**
     * 借出的连接代理。整个池能工作的关键就在 close() 这一个方法上：
     * try-with-resources 结束时会调用 conn.close()，如果这里真的关闭物理连接，
     * 池就白建了。所以 close() 被改成归还，其余方法原样转发给物理连接。
     *
     * 用 JDK 动态代理而不是自己写一个实现了 Connection 的类，是因为 Connection 有几十个方法，
     * 手写全部转发既冗长又容易漏，代理只需处理少数几个需要改写的方法。
     */
    private static final class PooledConnection {

        /** 工具类，不需要实例。 */
        private PooledConnection() {
        }

        /** 把物理连接包成代理，close 之外的方法原样转发。 */
        static Connection wrap(SimpleConnectionPool pool, Connection raw) {
            AtomicBoolean returned = new AtomicBoolean(false);
            return (Connection) Proxy.newProxyInstance(
                    Connection.class.getClassLoader(),
                    new Class<?>[]{Connection.class},
                    (proxy, method, args) -> {
                        String name = method.getName();
                        if ("close".equals(name)) {
                            // compareAndSet 保证重复 close 只归还一次，否则同一连接会被放回队列两次
                            if (returned.compareAndSet(false, true)) {
                                pool.release(raw);
                            }
                            return null;
                        }
                        if ("isClosed".equals(name)) {
                            return returned.get() || raw.isClosed();
                        }
                        if ("equals".equals(name)) {
                            return proxy == args[0];
                        }
                        if ("hashCode".equals(name)) {
                            return System.identityHashCode(proxy);
                        }
                        if ("toString".equals(name)) {
                            return "PooledConnection[" + pool.config.getFamily() + ", 已归还=" + returned.get() + "]";
                        }
                        try {
                            return method.invoke(raw, args);
                        } catch (InvocationTargetException e) {
                            // 反射调用会把异常包一层，这里拆开，让调用方看到的仍是原异常
                            throw e.getCause();
                        }
                    });
        }
    }
}

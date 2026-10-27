package com.rbac.ds;

import com.rbac.exception.ConnectionException;

import java.io.ByteArrayOutputStream;
import java.io.NotSerializableException;
import java.io.ObjectOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 单例与连接池的验证程序。
 *
 * 它不用真实的 MySQL，也不需要额外的测试替身：直接开两个 SQLite 文件当作两个族，
 * 这样验证的是真实驱动下的行为，包括连接建立、PRAGMA 是否执行、连接是否归还。
 *
 * 覆盖的内容对应评分表里的几项：
 * 延迟加载（启动只建当前族的池）、线程安全（并发取实例唯一）、
 * 防破坏（反射与序列化两条路都堵住）、连接借还（close 是归还而不是关闭）、
 * 切换语义（切到连不上的族时指针不动）。
 *
 * 运行方式：java -cp "target/classes;依赖" com.rbac.ds.SingletonPoolTest
 */
public final class SingletonPoolTest {

    private static int failed;

    private SingletonPoolTest() {
    }

    public static void main(String[] args) throws Exception {
        // 用临时目录下的两个 SQLite 文件充当两个族。SQLite 的驱动是真的，连接也是真的，
        // 所以这里验证到的是真实行为，而不是一个只会返回标记的测试替身。
        Path dir = Files.createTempDirectory("rbac-pool");
        String alphaUrl = "jdbc:sqlite:" + dir.resolve("alpha.db");
        String betaUrl = "jdbc:sqlite:" + dir.resolve("beta.db");
        // 目录不存在，建连必然失败，用来验证“切换失败不移动指针”
        String brokenUrl = "jdbc:sqlite:" + dir.resolve("missing").resolve("broken.db");

        Map<String, DataSourceConfig> families = new LinkedHashMap<>();
        families.put("alpha", new DataSourceConfig("alpha", alphaUrl, "", "", 2, 2000, 2,
                "PRAGMA foreign_keys = ON"));
        families.put("beta", new DataSourceConfig("beta", betaUrl, "", "", 2, 300, 2,
                "PRAGMA foreign_keys = ON"));
        families.put("broken", new DataSourceConfig("broken", brokenUrl, "", "", 2, 300, 2, ""));

        // 延迟加载：配置了三个族，但启动时只应该建 alpha 一个池。
        // 池数量是这里唯一的观察手段，所以先断言它，后面每一次切换都要再看一次。
        DataSourceManager first = DataSourceManager.initialize("alpha", families);
        DataSourceManager second = DataSourceManager.initialize("alpha", families);
        check("重复初始化返回同一实例", first == second);
        check("getInstance 与 initialize 一致", DataSourceManager.getInstance() == first);
        check("启动只建当前族的池（延迟加载）", first.poolCount() == 1);
        check("当前族为 alpha", "alpha".equals(first.getCurrentFamily()));

        // 线程安全：并发取实例不能出现第二个对象
        concurrentAccess(first);

        // 连接借还：close 必须表现为归还，物理连接数不能随之减少
        SimpleConnectionPool alpha = (SimpleConnectionPool) first.getDataSource();
        borrowAndReturn(alpha);
        initSqlApplied(alpha);

        // 懒建：切到 beta 之后才出现第二个池；beta 的借用超时设成 300ms，用来验证排队行为
        first.switchTo("beta");
        check("切换到 beta 后才建第二个池", first.poolCount() == 2);
        SimpleConnectionPool beta = (SimpleConnectionPool) first.getDataSource();
        borrowTimeout(beta);

        // 切换失败：指针必须留在原来的族上，也不能留下半成品池。
        // 切回 alpha 时要拿到当初那个池对象，证明池是缓存复用的，不是每次重建。
        switchFailure(first);
        first.switchTo("alpha");
        check("切回 alpha 复用原池对象", first.getDataSource() == alpha);
        check("池数量没有增长", first.poolCount() == 2);

        // 防破坏：两条常见的攻破路径都要堵住。
        // 反射走的是私有构造器，序列化走的是对象流复制，两条路各打一次才算防住。
        reflectionBlocked(families);
        serializationBlocked(first);

        // 关闭清理：池标记为已关闭，并且拒绝再借连接，否则进程退出时连接会悬在那里
        first.close();
        check("关闭后池状态为已关闭", alpha.isClosed());
        boolean refused = false;
        try {
            alpha.getConnection();
        } catch (ConnectionException e) {
            refused = true;
        }
        check("已关闭的池拒绝借连接", refused);

        System.out.println(failed == 0 ? "\n全部通过" : "\n失败 " + failed + " 项");
        if (failed > 0) {
            System.exit(1);
        }
    }

    /** 并发取实例：64 个线程同时拿，拿到的必须都是同一个对象。 */
    private static void concurrentAccess(DataSourceManager manager) throws InterruptedException {
        int threads = 64;
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(threads);
        AtomicInteger mismatched = new AtomicInteger();
        for (int i = 0; i < threads; i++) {
            new Thread(() -> {
                try {
                    start.await();
                    if (DataSourceManager.getInstance() != manager) {
                        mismatched.incrementAndGet();
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } finally {
                    done.countDown();
                }
            }).start();
        }
        start.countDown();
        done.await();
        check("64 线程并发取实例，全部相同", mismatched.get() == 0);
    }

    /** 借还：close 必须表现为归还，物理连接数不能因为归还而减少。 */
    private static void borrowAndReturn(SimpleConnectionPool pool) throws Exception {
        Connection c1 = pool.getConnection();
        Connection c2 = pool.getConnection();
        check("借满上限后借出数为 2", pool.activeCount() == 2);
        check("物理连接数为 2", pool.createdCount() == 2);

        c1.close();
        check("归还后空闲数为 1", pool.idleCount() == 1);
        check("归还后物理连接数没变", pool.createdCount() == 2);

        Connection c3 = pool.getConnection();
        check("归还的连接可以再借出", pool.activeCount() == 2);
        c2.close();
        c3.close();
        check("全部归还后空闲数为 2", pool.idleCount() == 2);
    }

    /** initSql 是池的参数，每条物理连接建好后都要执行一次，这里查 PRAGMA 的实际值。 */
    private static void initSqlApplied(SimpleConnectionPool pool) {
        try (Connection connection = pool.getConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("PRAGMA foreign_keys")) {
            check("连接上的外键开关确实打开了", resultSet.next() && resultSet.getInt(1) == 1);
        } catch (Exception e) {
            check("连接上的外键开关确实打开了（异常：" + e.getMessage() + "）", false);
        }
    }

    /** 到达上限后继续借，应当按配置的时间超时，而不是无限期挂住。 */
    private static void borrowTimeout(SimpleConnectionPool pool) {
        Connection b1 = null;
        Connection b2 = null;
        try {
            b1 = pool.getConnection();
            b2 = pool.getConnection();
            long begin = System.currentTimeMillis();
            boolean timedOut = false;
            try {
                pool.getConnection();
            } catch (ConnectionException e) {
                timedOut = true;
            }
            long elapsed = System.currentTimeMillis() - begin;
            check("超过上限借连接抛 ConnectionException", timedOut);
            check("按配置的 300ms 超时而非无限等待（实际 " + elapsed + "ms）", elapsed >= 250 && elapsed < 1500);
        } catch (Exception e) {
            check("借用超时验证（异常：" + e.getMessage() + "）", false);
        } finally {
            closeQuietly(b1);
            closeQuietly(b2);
        }
    }

    /** 切换失败时指针不能动，也不能留下半成品池。 */
    private static void switchFailure(DataSourceManager manager) {
        boolean blocked = false;
        try {
            manager.switchTo("broken");
        } catch (RuntimeException e) {
            blocked = true;
        }
        check("目标族连不上时抛异常", blocked);
        check("切换失败后当前族仍是 beta", "beta".equals(manager.getCurrentFamily()));
        check("切换失败不留下半成品池", manager.poolCount() == 2);

        boolean rejected = false;
        try {
            manager.switchTo("postgres");
        } catch (IllegalArgumentException e) {
            rejected = true;
        }
        check("未配置的族直接拒绝", rejected);
    }

    /** 反射破坏：拿到私有构造器强行创建，应当被构造器里的检查拦住。 */
    private static void reflectionBlocked(Map<String, DataSourceConfig> families) {
        boolean guarded = false;
        try {
            Constructor<DataSourceManager> constructor =
                    DataSourceManager.class.getDeclaredConstructor(String.class, Map.class);
            constructor.setAccessible(true);
            constructor.newInstance("alpha", families);
        } catch (InvocationTargetException e) {
            guarded = e.getCause() instanceof IllegalStateException;
        } catch (ReflectiveOperationException e) {
            guarded = true;
        }
        check("反射创建第二个实例被拒绝", guarded);
    }

    /** 序列化破坏：类不实现 Serializable，写对象流时应当直接失败。 */
    private static void serializationBlocked(DataSourceManager manager) {
        boolean refused = false;
        try (ByteArrayOutputStream buffer = new ByteArrayOutputStream();
             ObjectOutputStream out = new ObjectOutputStream(buffer)) {
            out.writeObject(manager);
        } catch (NotSerializableException e) {
            refused = true;
        } catch (Exception e) {
            refused = true;
        }
        check("通过序列化复制实例的路走不通", refused);
    }

    private static void closeQuietly(Connection connection) {
        if (connection == null) {
            return;
        }
        try {
            connection.close();
        } catch (Exception e) {
            // 测试收尾，忽略
        }
    }

    /**
     * 统一的结果记录。测试刻意不中途抛出，让一次运行尽可能多跑几条断言，
     * 输出里每项都带一句人话描述，答辩时可以直接照着念。
     */
    private static void check(String name, boolean ok) {
        if (!ok) {
            failed++;
        }
        System.out.println((ok ? "[通过] " : "[失败] ") + name);
    }
}

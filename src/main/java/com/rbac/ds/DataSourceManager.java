package com.rbac.ds;

import com.rbac.factory.DaoFactory;

import javax.sql.DataSource;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * 数据源管理器，全局单例。它管三样东西：各族的连接池、各族的 DAO 工厂、当前生效的是哪一族。
 *
 * 单例在这里不是为了省对象，而是为了给连接池这种稀缺资源设一个唯一的发放入口。
 * 若允许每处代码自己 new 一个池，几个并发请求就能把数据库的连接数打满，
 * 而这种错误在单机低并发测试里几乎看不出来。
 *
 * 唯一性分两层：管理器全局一个；每个数据库族的池也只能有一个。
 * 对外只暴露“当前族”的那一个池，所以使用方看到的是唯一的，内部实际按族各存一份。
 *
 * 线程模型：初始化靠双重检查锁定，建成之后读实例只是一次 volatile 读，不进锁；
 * 池表与工厂表用 ConcurrentHashMap，切换当前族只写一个 volatile 字段。
 * 因此运行期切换不需要停掉任何线程，已经在跑的查询也不会被打断，
 * 代价是切换瞬间不同线程可能短暂看到不同的当前族，这在演示场景里可以接受。
 */
public final class DataSourceManager implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(DataSourceManager.class.getName());

    /** volatile 是双重检查锁定的必要条件，少了它实例的字段赋值可能被重排到引用赋值之后。 */
    private static volatile DataSourceManager instance;

    /** 各族配方的注册表，决定“哪些族的池可以建”。 */
    private final Map<String, DataSourceConfig> configs;
    /** 已建成的池。懒建且建成后不销毁，切回原族时连接可以直接复用。 */
    private final Map<String, SimpleConnectionPool> pools = new ConcurrentHashMap<>();
    /** 工厂注册表，由装配层在启动阶段按配置逐个注册。 */
    private final Map<String, DaoFactory> factories = new ConcurrentHashMap<>();
    /** 当前生效的族。切换时只改这个指针，不动池。 */
    private volatile String currentFamily;

    /**
     * 私有构造器是单例的第一道防线。
     * 这里额外加一次检查，是因为反射能绕开 private：只要拿到 Constructor 并 setAccessible，
     * 就能再 new 一个出来。构造时发现实例已存在就直接拒绝，把这个口子堵上。
     *
     * 另一个常见的破坏手段是反序列化，本类刻意不实现 Serializable，
     * 序列化第一步就会抛 NotSerializableException，这条路自然不存在。
     */
    private DataSourceManager(String currentFamily, Map<String, DataSourceConfig> families) {
        if (instance != null) {
            throw new IllegalStateException("单例已存在，禁止通过反射创建第二个实例");
        }
        if (families == null || families.isEmpty()) {
            throw new IllegalArgumentException("未提供任何数据库族配置");
        }
        this.configs = Collections.unmodifiableMap(new LinkedHashMap<>(families));
        if (currentFamily == null || !configs.containsKey(currentFamily)) {
            throw new IllegalArgumentException("当前族 " + currentFamily + " 未配置，可选：" + configs.keySet());
        }
        this.currentFamily = currentFamily;
        // 当前族启动即建，让配置错误在这一步就暴露；其余族等切换时再建
        this.pools.put(currentFamily, new SimpleConnectionPool(configs.get(currentFamily)));
    }

    /**
     * 初始化单例，重复调用返回同一个实例。
     *
     * 双重检查锁定：先不加锁读一次，实例已存在时完全不进同步块，
     * 这样初始化完成之后每次取实例只是一次 volatile 读，不产生锁开销；
     * 进锁后再查一次，防止两个线程先后进入同步块各建一个实例。
     */
    public static DataSourceManager initialize(String currentFamily, Map<String, DataSourceConfig> families) {
        DataSourceManager local = instance;
        if (local == null) {
            synchronized (DataSourceManager.class) {
                local = instance;
                if (local == null) {
                    local = new DataSourceManager(currentFamily, families);
                    // volatile 写，保证构造器里的字段赋值先于引用对外可见，否则其他线程可能拿到半成品
                    instance = local;
                    LOG.info("数据源管理器初始化完成，当前族 " + currentFamily + "，已配置族 " + local.configs.keySet());
                }
            }
        }
        return local;
    }

    /**
     * 取全局实例。未初始化时直接报错而不是自动初始化，
     * 因为自动初始化需要连接参数，如果这里临时编一份默认值，配置错误就会被静默吞掉。
     */
    public static DataSourceManager getInstance() {
        DataSourceManager local = instance;
        if (local == null) {
            throw new IllegalStateException("DataSourceManager 尚未初始化，请先调用 initialize");
        }
        return local;
    }

    /** 当前生效的族名，与注册表的 key 一致。 */
    public String getCurrentFamily() {
        return currentFamily;
    }

    /** 当前族的数据源，DAO 拿到的就是它。 */
    public DataSource getDataSource() {
        return poolOf(currentFamily);
    }

    /** 指定族的数据源，只用于结构校验与两库对比，业务代码不应调用。 */
    public DataSource getDataSource(String family) {
        return poolOf(family);
    }

    /**
     * 运行期切换当前族。
     *
     * 顺序不能反：先确认目标族已配置，再确保它的池可用，最后才移动指针。
     * 如果先改指针再建池，目标族连不上时就会留下“指针指向一个不存在的池”的中间状态，
     * 之后所有取连接的操作都会失败，而且错误信息完全看不出是切换造成的。
     */
    public void switchTo(String family) {
        if (family == null || !configs.containsKey(family)) {
            throw new IllegalArgumentException("未知数据库族：" + family + "，可选：" + configs.keySet());
        }
        if (family.equals(currentFamily)) {
            return;
        }
        String from = currentFamily;
        poolOf(family);
        this.currentFamily = family;
        LOG.info("数据源已切换：" + from + " -> " + family);
    }

    /**
     * 懒建：同一族只会建一次，并发首次切换也不会造出两个池。
     * computeIfAbsent 对同一个 key 只允许一个线程进入映射函数，这一点比“先查再放”可靠，
     * 后者在并发下会检查通过两次。
     *
     * 建池失败不会留下缓存条目，所以下次调用会重新尝试，这样本地把数据库装好之后不用重启程序。
     */
    private SimpleConnectionPool poolOf(String family) {
        DataSourceConfig config = configs.get(family);
        if (config == null) {
            throw new IllegalArgumentException("未知数据库族：" + family + "，可选：" + configs.keySet());
        }
        return pools.computeIfAbsent(family, key -> new SimpleConnectionPool(config));
    }

    /**
     * 注册一个族的工厂。key 由工厂自报，装配层不需要知道任何族名字符串，
     * 于是“族名”这个知识只存在于配置文件和各族工厂里，新增一族不必改动本类。
     */
    public void registerFactory(DaoFactory factory) {
        factories.put(factory.getProductFamily(), factory);
        LOG.info("已注册 DAO 工厂：" + factory.getProductFamily() + " -> " + factory.getClass().getSimpleName());
    }

    /** 当前族的工厂。未注册说明装配阶段漏了一步，这里直接失败而不是返回 null。 */
    public DaoFactory getCurrentFactory() {
        DaoFactory factory = factories.get(currentFamily);
        if (factory == null) {
            throw new IllegalStateException("族 " + currentFamily + " 尚未注册工厂，已注册：" + factories.keySet());
        }
        return factory;
    }

    /** 全部已配置的族名，启动自检时用来提示可选项。 */
    public Set<String> availableFamilies() {
        return configs.keySet();
    }

    /** 已建成的池数量，用来观察懒建是否按预期发生。 */
    public int poolCount() {
        return pools.size();
    }

    /** 关闭所有池。进程退出前必须调用，否则池里的物理连接会让进程迟迟不结束。 */
    @Override
    public void close() {
        for (SimpleConnectionPool pool : pools.values()) {
            pool.close();
        }
        pools.clear();
        LOG.info("数据源管理器已关闭");
    }
}

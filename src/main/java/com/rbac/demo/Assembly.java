package com.rbac.demo;

import com.rbac.config.AppConfig;
import com.rbac.config.DbConfig;
import com.rbac.ds.DataSourceManager;
import com.rbac.exception.ConfigException;
import com.rbac.factory.DaoFactory;
import com.rbac.init.DbInitializer;
import com.rbac.service.PermissionService;
import com.rbac.service.RoleService;
import com.rbac.service.UserService;
import com.rbac.service.impl.PermissionServiceImpl;
import com.rbac.service.impl.RoleServiceImpl;
import com.rbac.service.impl.UserServiceImpl;
import com.rbac.tx.TransactionTemplate;

import javax.sql.DataSource;
import java.lang.reflect.InvocationTargetException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 装配器：把配置、单例、工厂、初始化器接起来，是唯一知道“当前用哪个族”的地方。
 *
 * 这里集中了三个容易散落各处的知识：
 * 一是族名到工厂类、初始化器类的映射，来自配置而不是源码；
 * 二是“注册工厂”这个动作发生在什么时机，即先有池、再有工厂、最后注册进单例；
 * 三是对象之间的依赖方向，装配层依赖所有实现，而单例、工厂、DAO 都不依赖装配层。
 *
 * 源码里不出现任何族名与具体实现类名，加一族只是加一组配置键和几个新类。
 */
public final class Assembly implements AutoCloseable {

    private final DbConfig config;
    private final DataSourceManager manager;
    /** 已创建的工厂，按族缓存，避免每次切换都反射新建一个。 */
    private final Map<String, DaoFactory> factories = new LinkedHashMap<>();

    /** 私有构造：装配顺序固定，外部只能从 bootstrap 进来。 */
    private Assembly(DbConfig config) {
        this.config = config;
        // 单例只接收“当前族 + 各族参数”，不知道配置文件的存在
        this.manager = DataSourceManager.initialize(config.getCurrentFamily(), config.getFamilies());
        bind(config.getCurrentFamily());
    }

    /** 读配置并完成首次装配。配置有问题时在这里就失败，不会拖到第一次查询。 */
    public static Assembly bootstrap() {
        return new Assembly(AppConfig.load());
    }

    /** 本次装配读到的配置快照。 */
    public DbConfig config() {
        return config;
    }

    /** 暴露单例本体，演示程序用它观察实例身份和已建池数量。 */
    public DataSourceManager manager() {
        return manager;
    }

    /** 当前族名取自单例而不是配置，保证与实际连着的库一致。 */
    public String currentFamily() {
        return manager.getCurrentFamily();
    }

    /** 当前族的工厂，业务代码创建 DAO 的唯一入口。 */
    public DaoFactory currentFactory() {
        return manager.getCurrentFactory();
    }

    /**
     * 当前族上的权限服务。
     *
     * 每次调用都新建，不做缓存。服务本身不持有状态，状态全在数据库里，
     * 新建的开销只是几个对象；换来的是切换族之后拿到的服务自动连到新库，
     * 不需要再写一段“切换时清理业务层缓存”的代码。
     */
    public PermissionService permissionService() {
        return new PermissionServiceImpl(currentFactory().createPermissionDao());
    }

    /** 当前族上的角色服务。它复用同一个权限服务实例，保证分配与查询看到的权限集合一致。 */
    public RoleService roleService() {
        return roleService(permissionService());
    }

    /** 当前族上的用户服务。权限服务由外部传入，便于与角色服务共用同一个实例。 */
    public UserService userService() {
        PermissionService permissionService = permissionService();
        DaoFactory factory = currentFactory();
        return new UserServiceImpl(factory.createUserDao(), factory.createRoleDao(),
                permissionService, new TransactionTemplate(manager.getDataSource()));
    }

    /** 用同一个权限服务组装角色服务，避免两个服务各自持有一份权限视图。 */
    private RoleService roleService(PermissionService permissionService) {
        return new RoleServiceImpl(currentFactory().createRoleDao(), permissionService,
                new TransactionTemplate(manager.getDataSource()));
    }

    /**
     * 运行期切换：先让目标族的工厂就位，成功后才移动指针。
     * 因此切到一个连不上的族时，当前族完全不受影响，这一点在演示里可以直接观察到。
     */
    public void switchTo(String family) {
        if (!config.familyNames().contains(family)) {
            throw new ConfigException("未知数据库族：" + family + "，可选：" + config.familyNames());
        }
        bind(family);
        manager.switchTo(family);
    }

    /**
     * 在当前族上执行本族的初始化脚本，让演示从零可跑，不依赖事先手工执行 SQL。
     *
     * 具体用哪个脚本由该族的初始化器决定，装配层只负责按配置里的类名把实现造出来，
     * 因此这里不需要知道“mysql 对应哪个文件”这类知识。
     */
    public void resetSchema() {
        String family = manager.getCurrentFamily();
        String className = config.initializerClassName(family);
        Class<?> type = loadClass(className, family, "initializerClass");
        DbInitializer initializer;
        try {
            Object instance = type.getConstructor().newInstance();
            if (!(instance instanceof DbInitializer)) {
                throw new ConfigException(className + " 未实现 " + DbInitializer.class.getName());
            }
            initializer = (DbInitializer) instance;
        } catch (NoSuchMethodException e) {
            throw new ConfigException(className + " 缺少无参构造器", e);
        } catch (InvocationTargetException e) {
            throw rethrow(e, "实例化初始化器失败：" + className);
        } catch (ReflectiveOperationException e) {
            throw new ConfigException("实例化初始化器失败：" + className, e);
        }
        initializer.initialize(manager.getDataSource());
    }

    /**
     * 创建并注册指定族的工厂，只在首次遇到该族时做一次。
     *
     * 顺序有讲究：先向单例要该族的池，再把池注入工厂的构造器，最后把工厂注册回单例。
     * 这样“同族三个 DAO 共用一个池”是结构保证，而不是靠调用方自觉传同一个对象。
     */
    private void bind(String family) {
        DaoFactory factory = factories.get(family);
        if (factory == null) {
            String className = config.factoryClassName(family);
            Class<?> type = loadClass(className, family, "factoryClass");
            DataSource dataSource = manager.getDataSource(family);
            try {
                Object instance = type.getConstructor(DataSource.class).newInstance(dataSource);
                if (!(instance instanceof DaoFactory)) {
                    throw new ConfigException(className + " 未实现 " + DaoFactory.class.getName());
                }
                factory = (DaoFactory) instance;
                // 族一致性校验：配置里把某族的 factoryClass 写成了另一族的工厂时，
                // 这里立刻拦下。否则注册表里 key 是 sqlite、池是 sqlite，工厂却产出 MySQL 的 DAO，
                // 直到联表查询报错才会暴露。
                String reported = factory.getProductFamily();
                if (!family.equals(reported)) {
                    throw new ConfigException("族 " + family + " 配置的工厂 " + className
                            + " 自报族名为 " + reported + "，装配中止：跨族混用会让同族三个 DAO 落到不同库上");
                }
            } catch (NoSuchMethodException e) {
                throw new ConfigException(className + " 缺少接收 DataSource 的构造器", e);
            } catch (InvocationTargetException e) {
                throw rethrow(e, "实例化工厂失败：" + className);
            } catch (ReflectiveOperationException e) {
                throw new ConfigException("实例化工厂失败：" + className, e);
            }
            factories.put(family, factory);
        }
        manager.registerFactory(factory);
    }

    /**
     * 按类名加载实现类。类名来自配置，因此拼错或漏配都会在这里变成一条可读的错误，
     * 而不是运行到一半才出现空指针。
     */
    private static Class<?> loadClass(String className, String family, String key) {
        if (className == null || className.isEmpty()) {
            throw new ConfigException("族 " + family + " 未配置 " + key + "，装配层无法确定该用哪个实现");
        }
        try {
            return Class.forName(className);
        } catch (ClassNotFoundException e) {
            throw new ConfigException("族 " + family + " 的 " + key + " 指向不存在的类：" + className, e);
        }
    }

    /** 构造函数内部抛出的业务异常要原样抛出，不要被包成配置错误。 */
    private static RuntimeException rethrow(InvocationTargetException e, String message) {
        Throwable cause = e.getCause();
        if (cause instanceof RuntimeException) {
            return (RuntimeException) cause;
        }
        return new ConfigException(message, cause == null ? e : cause);
    }

    /** 关闭所有池。演示结束时必须调用，否则进程会拖着连接不退出。 */
    @Override
    public void close() {
        manager.close();
    }
}

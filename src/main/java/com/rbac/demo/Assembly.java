package com.rbac.demo;

import com.rbac.config.AppConfig;
import com.rbac.config.DbConfig;
import com.rbac.ds.DataSourceManager;
import com.rbac.exception.ConfigException;
import com.rbac.factory.DaoFactory;
import com.rbac.init.DbInitializer;
import com.rbac.pattern.observer.BusinessEventSubject;
import com.rbac.pattern.observer.EventSubject;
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
import java.util.concurrent.ConcurrentHashMap;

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

    /**
     * 已装配好的业务服务，按族缓存。
     *
     * 这里必须缓存，不能每次调用都 new：服务内部有权限缓存，实例一换缓存就没了，
     * 而"每次请求新建一个服务"等于让缓存永远命不中。缓存之后同一族的服务是同一个对象，
     * 缓存才有意义。切族时按族名取，切回来还是原来那个，与连接池按族复用的口径一致。
     */
    private final Map<String, Services> servicesByFamily = new ConcurrentHashMap<>();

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
     * 按族缓存，同一个族反复取到的是同一个实例。服务本身不持有业务状态，
     * 但它持有权限缓存，实例一换缓存就白做了。切族之后按族名取到另一个实例，
     * 两个族的缓存互不干扰。
     */
    public PermissionService permissionService() {
        return services().permission;
    }

    /** 当前族上的角色服务。它复用同一个权限服务实例，保证分配与查询看到的权限集合一致。 */
    public RoleService roleService() {
        return services().role;
    }

    /** 当前族上的用户服务。同样复用当前族的权限服务实例。 */
    public UserService userService() {
        return services().user;
    }

    /**
     * 取当前族的一套服务，没有就装配一套。
     *
     * 三个服务共享同一个 PermissionService，否则角色服务分配完权限、用户服务还拿着一份旧视图，
     * 缓存失效的版本号虽然能兜住，但同一个进程里出现两个权限视图本身就是隐患。
     */
    private Services services() {
        String family = manager.getCurrentFamily();
        return servicesByFamily.computeIfAbsent(family, key -> {
            DaoFactory factory = currentFactory();
            // 主题也按族缓存：审计监听器依赖本族的 AuditLogDao，切族后必须换一套
            BusinessEventSubject subject = new BusinessEventSubject();
            PermissionService permission = new PermissionServiceImpl(factory.createPermissionDao());
            RoleService role = new RoleServiceImpl(factory.createRoleDao(), permission,
                    new TransactionTemplate(manager.getDataSource()), subject);
            UserService user = new UserServiceImpl(factory.createUserDao(), factory.createRoleDao(),
                    permission, new TransactionTemplate(manager.getDataSource()), subject);
            return new Services(permission, role, user, subject);
        });
    }

    /**
     * 当前族的事件主题。
     *
     * 监听器由调用方登记（演示程序或 Web 层的启动代码），装配层不替业务决定
     * “要不要审计、要不要打印”。这里只保证同一族的三个服务共用同一个主题，
     * 否则用户在用户服务上登记监听器，角色服务发的事件它收不到。
     */
    public EventSubject eventSubject() {
        return services().subject;
    }

    /** 一个族上装配好的三个服务与事件主题，只是用来打包，没有别的行为。 */
    private static final class Services {

        private final PermissionService permission;
        private final RoleService role;
        private final UserService user;
        private final BusinessEventSubject subject;

        private Services(PermissionService permission, RoleService role, UserService user,
                         BusinessEventSubject subject) {
            this.permission = permission;
            this.role = role;
            this.user = user;
            this.subject = subject;
        }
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

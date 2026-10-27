package com.rbac.config;

import com.rbac.ds.DataSourceConfig;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 配置解析结果：当前族 + 各族的池参数 + 各族的工厂与初始化器类名。
 *
 * 纯数据对象，只在装配层传递；单例拿不到它，工厂接口也拿不到它。
 * 这条边界是手册那条“禁止把连接串与连接池配置写进抽象工厂接口”的具体落实：
 * 配置对象一旦能顺着工厂接口往下走，接口就等于间接承载了环境信息。
 *
 * 构造时就把“当前族必须是已配置的族”校验掉，避免程序带着一个不存在的族跑到运行阶段。
 */
public final class DbConfig {

    private final String currentFamily;
    private final Map<String, DataSourceConfig> families;
    /** 族名 -> 工厂全限定类名，装配层据此反射创建，源码里不出现任何具体工厂名。 */
    private final Map<String, String> factoryClasses;
    /** 族名 -> 初始化器全限定类名，同样由配置指定。 */
    private final Map<String, String> initializerClasses;

    /** 不带工厂与初始化器映射的构造，供只需要连接参数的测试使用。 */
    public DbConfig(String currentFamily, Map<String, DataSourceConfig> families) {
        this(currentFamily, families, Collections.emptyMap(), Collections.emptyMap());
    }

    public DbConfig(String currentFamily,
                    Map<String, DataSourceConfig> families,
                    Map<String, String> factoryClasses,
                    Map<String, String> initializerClasses) {
        if (currentFamily == null || currentFamily.trim().isEmpty()) {
            throw new IllegalArgumentException("缺少 db.current，无法确定当前使用哪个数据库族");
        }
        if (families == null || families.isEmpty()) {
            throw new IllegalArgumentException("未配置任何数据库族，至少需要一组 db.<族>.* 参数");
        }
        this.currentFamily = currentFamily.trim();
        this.families = Collections.unmodifiableMap(new LinkedHashMap<>(families));
        this.factoryClasses = Collections.unmodifiableMap(new LinkedHashMap<>(
                factoryClasses == null ? Collections.emptyMap() : factoryClasses));
        this.initializerClasses = Collections.unmodifiableMap(new LinkedHashMap<>(
                initializerClasses == null ? Collections.emptyMap() : initializerClasses));
        if (!this.families.containsKey(this.currentFamily)) {
            throw new IllegalArgumentException("db.current=" + this.currentFamily
                    + " 未在配置中定义，可选：" + this.families.keySet());
        }
    }

    /** 该族的工厂类名，未配置返回 null。 */
    public String factoryClassName(String family) {
        return factoryClasses.get(family);
    }

    /** 该族的初始化器类名，未配置返回 null。 */
    public String initializerClassName(String family) {
        return initializerClasses.get(family);
    }

    /** 当前生效的族名，与注册表的 key 是同一个字符串。 */
    public String getCurrentFamily() {
        return currentFamily;
    }

    /** 各族的连接与池参数，单例初始化时要用。 */
    public Map<String, DataSourceConfig> getFamilies() {
        return families;
    }

    /** 全部已配置的族名，用于启动自检与演示遍历。 */
    public Set<String> familyNames() {
        return families.keySet();
    }

    /** 只输出族名，避免把各族参数（含口令）带进日志。 */
    @Override
    public String toString() {
        return "current=" + currentFamily + ", families=" + families.keySet();
    }
}

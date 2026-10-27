package com.rbac.config;

import com.rbac.ds.DataSourceConfig;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Properties;
import java.util.Set;

/**
 * 配置装载器。整个项目只有这里接触配置文件的格式，其余代码拿到的都是普通对象。
 *
 * 之所以不让单例自己去读文件，是因为单例一旦认识 Properties，就跟配置格式绑死了：
 * 将来换成环境变量或命令行参数，要改的是单例；测试时也没法注入另一套参数。
 * 现在依赖方向是单向的：装配层读配置，转成参数对象交给单例，单例不知道文件存在。
 */
public final class AppConfig {

    private static final String DEFAULT_RESOURCE = "db.properties";

    /** 工具类，不需要实例。 */
    private AppConfig() {
    }

    /** 用默认配置文件初始化。 */
    public static DbConfig load() {
        return load(DEFAULT_RESOURCE);
    }

    /**
     * 指定资源名加载并解析成 DbConfig，便于测试时换一份配置。
     *
     * 当前族允许被启动参数覆盖，这是“配置驱动切换”的落点：
     * 换数据库时连文件都不用改，加一个 -Ddb.current=sqlite 即可。
     */
    public static DbConfig load(String resource) {
        Properties props = read(resource);
        // 优先级：启动参数 -Ddb.current=xxx > 配置文件
        String override = System.getProperty("db.current");
        String current = override != null && !override.trim().isEmpty()
                ? override.trim()
                : required(props, "db.current");

        // 从 db.<族>.<参数> 的键名反推有哪些族，这样加一族只要加一组键，解析代码不用动
        Set<String> families = new LinkedHashSet<>();
        for (String key : props.stringPropertyNames()) {
            String[] parts = key.split("\\.");
            if (parts.length >= 3 && "db".equals(parts[0])) {
                families.add(parts[1]);
            }
        }
        if (families.isEmpty()) {
            throw new IllegalStateException(resource + " 中未找到任何 db.<族>.* 配置");
        }

        Map<String, DataSourceConfig> configs = new LinkedHashMap<>();
        Map<String, String> factoryClasses = new LinkedHashMap<>();
        Map<String, String> initializerClasses = new LinkedHashMap<>();
        for (String family : families) {
            String prefix = "db." + family + ".";
            configs.put(family, new DataSourceConfig(
                    family,
                    required(props, prefix + "url"),
                    props.getProperty(prefix + "username", ""),
                    props.getProperty(prefix + "password", ""),
                    intOf(props, prefix + "pool.maxSize", 5),
                    longOf(props, prefix + "pool.borrowTimeoutMillis", 3000L),
                    intOf(props, prefix + "pool.validateTimeoutSeconds", 2),
                    props.getProperty(prefix + "initSql", "")));
            // 工厂与初始化器的类名也由配置给出，装配时反射创建，源码里不出现具体族名
            putIfPresent(factoryClasses, family, props.getProperty(prefix + "factoryClass"));
            putIfPresent(initializerClasses, family, props.getProperty(prefix + "initializerClass"));
        }
        return new DbConfig(current, configs, factoryClasses, initializerClasses);
    }

    /** 值存在才记录，缺省时保留“未配置”的语义，由装配层决定是报错还是跳过。 */
    private static void putIfPresent(Map<String, String> target, String key, String value) {
        if (value != null && !value.trim().isEmpty()) {
            target.put(key, value.trim());
        }
    }

    /**
     * 必须走 classpath 读取。用 File 读 src/main/resources 在 IDE 里能跑，
     * 一旦打成 jar 就会失败，因为 jar 里根本没有这个目录结构。
     */
    private static Properties read(String resource) {
        InputStream in = AppConfig.class.getClassLoader().getResourceAsStream(resource);
        if (in == null) {
            throw new IllegalStateException("classpath 下找不到 " + resource + "，请确认它在 src/main/resources 中");
        }
        Properties props = new Properties();
        // 显式指定 UTF-8：Properties.load(InputStream) 按 ISO-8859-1 解析，中文注释会乱码
        try (InputStream stream = in;
             InputStreamReader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            props.load(reader);
        } catch (IOException e) {
            throw new IllegalStateException("读取 " + resource + " 失败", e);
        }
        return props;
    }

    /** 必填项：缺失或空白都当成错误，不让空串流到下游。 */
    private static String required(Properties props, String key) {
        String value = props.getProperty(key);
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalStateException("配置项缺失或为空：" + key);
        }
        return value.trim();
    }

    /** 有默认值的整数项。写了值但写错类型时报错，而不是悄悄退回默认值。 */
    private static int intOf(Properties props, String key, int defaultValue) {
        String value = props.getProperty(key);
        if (value == null || value.trim().isEmpty()) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("配置项 " + key + " 不是整数：" + value, e);
        }
    }

    /** 有默认值的长整数项，与 intOf 一样，写错类型就报错而不是悄悄退回默认值。 */
    private static long longOf(Properties props, String key, long defaultValue) {
        String value = props.getProperty(key);
        if (value == null || value.trim().isEmpty()) {
            return defaultValue;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException("配置项 " + key + " 不是整数：" + value, e);
        }
    }
}

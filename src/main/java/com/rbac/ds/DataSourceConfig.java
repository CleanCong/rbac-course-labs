package com.rbac.ds;

/**
 * 单个数据库族的连接参数与池参数，纯数据对象。
 *
 * 把它单独做成一个类而不是散着传七八个参数，有两个实际原因：
 * 一是所有校验集中在构造器里，参数不合法就建不出对象，不会有半套配置流到建池那一步；
 * 二是它只在装配层和单例之间传递，不会沿着工厂接口往下走，
 * 手册禁止“把连接串与连接池配置写进抽象工厂接口”，这个类的存在范围就是那条红线的边界。
 */
public final class DataSourceConfig {

    /** 族名，同时充当注册表的 key，必须与配置里 db.<族> 的族名一致。 */
    private final String family;
    /** JDBC 连接串，带方言细节，因此只允许出现在配置文件中。 */
    private final String url;
    private final String username;
    private final String password;
    /** 池内物理连接上限，超过这个数再借就要等待。 */
    private final int maxSize;
    /** 借连接的最长等待毫秒数，等待结束仍拿不到就抛异常，而不是无限期挂住。 */
    private final long borrowTimeoutMillis;
    /** 传给 Connection.isValid 的超时秒数，用于借出前的健康检查。 */
    private final int validateTimeoutSeconds;
    /** 每条物理连接建立后要执行的语句，SQLite 的 PRAGMA 就放在这里。 */
    private final String initSql;

    /** 参数校验集中在构造器，写错的配置在装配阶段就失败，不会带到第一条 SQL 上。 */
    public DataSourceConfig(String family, String url, String username, String password,
                            int maxSize, long borrowTimeoutMillis,
                            int validateTimeoutSeconds, String initSql) {
        this.family = requireText(family, "族名");
        this.url = requireText(url, "url");
        // 账号密码允许为空：SQLite 不需要账号，MySQL 在某些本地配置下也可以免密
        this.username = username == null ? "" : username;
        this.password = password == null ? "" : password;
        if (maxSize < 1) {
            throw new IllegalArgumentException("db." + family + ".pool.maxSize 必须 >= 1，当前为 " + maxSize);
        }
        if (borrowTimeoutMillis < 1) {
            throw new IllegalArgumentException("db." + family + ".pool.borrowTimeoutMillis 必须 >= 1，当前为 " + borrowTimeoutMillis);
        }
        if (validateTimeoutSeconds < 1) {
            throw new IllegalArgumentException("db." + family + ".pool.validateTimeoutSeconds 必须 >= 1，当前为 " + validateTimeoutSeconds);
        }
        this.maxSize = maxSize;
        this.borrowTimeoutMillis = borrowTimeoutMillis;
        this.validateTimeoutSeconds = validateTimeoutSeconds;
        this.initSql = initSql == null ? "" : initSql.trim();
    }

    /** 必填文本的统一校验，避免每个字段各写一遍判空。 */
    private static String requireText(String value, String name) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException("数据源参数缺少" + name);
        }
        return value.trim();
    }

    /** 族名，同时作为注册表的 key。 */
    public String getFamily() {
        return family;
    }

    /** 连接串，池建物理连接时用它。 */
    public String getUrl() {
        return url;
    }

    /** 账号，SQLite 族为空串。 */
    public String getUsername() {
        return username;
    }

    /** 口令，只交给驱动，任何日志与异常消息里都不出现。 */
    public String getPassword() {
        return password;
    }

    /** 池内物理连接上限。 */
    public int getMaxSize() {
        return maxSize;
    }

    /** 借连接的最长等待时间，超时抛 ConnectionException。 */
    public long getBorrowTimeoutMillis() {
        return borrowTimeoutMillis;
    }

    /** 连接可用性校验的超时秒数，传给 Connection.isValid。 */
    public int getValidateTimeoutSeconds() {
        return validateTimeoutSeconds;
    }

    /** 每条物理连接建立后执行的语句，如 SQLite 的 PRAGMA foreign_keys = ON；为空表示不需要。 */
    public String getInitSql() {
        return initSql;
    }

    /** 用于日志，刻意不含密码，避免连接串与口令进入日志文件。 */
    public String describe() {
        return family + " -> " + url + " (maxSize=" + maxSize + ")";
    }

    /** 打印时只给族名、连接串与上限，去掉账号口令。 */
    @Override
    public String toString() {
        return describe();
    }
}

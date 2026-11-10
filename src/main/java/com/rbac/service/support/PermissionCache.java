package com.rbac.service.support;

import java.util.concurrent.atomic.AtomicLong;

/**
 * 权限缓存的版本号。
 *
 * 缓存要解决的是重复计算，但缓存本身会带来一个新问题：数据改了而缓存不知道。
 * 常见做法是在每个写方法末尾调一次"清除缓存"，问题是只要漏一处，那份缓存就永远脏着，
 * 而且症状是"权限改了没生效"，排查起来极其费时间。
 *
 * 这里换一种做法：不维护"要清哪些缓存"，只维护一个全局版本号。
 * 任何写操作调一次 invalidate，版本号加一；缓存项记住自己生成时的版本，
 * 读的时候发现版本对不上就整份作废重建。漏调的后果只是缓存多活一会儿，
 * 而且判断逻辑只有一处，不会出现"某类缓存清了、某类没清"。
 *
 * 局限要说清楚：它只能感知经过 Service 层的写操作。如果有人绕过业务层直接改数据库，
 * 版本号不会变。这在分层架构里是可以接受的约束——写操作本来就该走 Service。
 */
public final class PermissionCache {

    /** 当前版本号。从 0 开始，每次写操作加一。 */
    private static final AtomicLong VERSION = new AtomicLong();

    /** 工具类，不需要实例。 */
    private PermissionCache() {
    }

    /** 取当前版本号。缓存用自己的版本和它比对，不一致就重建。 */
    public static long version() {
        return VERSION.get();
    }

    /**
     * 声明权限数据已变化，让所有缓存作废。
     *
     * 新增任何会改动 permissions、role_permissions、user_roles 或 roles.status 的方法时，
     * 都要在它返回之前调用这里，否则读到的仍是旧数据。
     */
    public static void invalidate() {
        VERSION.incrementAndGet();
    }
}

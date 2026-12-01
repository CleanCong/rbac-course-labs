package com.rbac.security.proxy;

import java.lang.reflect.Proxy;
import java.util.Objects;

/**
 * 动态权限代理工厂。
 *
 * 用 JDK 原生 Proxy 为任意业务接口生成带权限校验的代理。真实对象可以是
 * UserServiceImpl、RoleServiceImpl，也可以是静态代理；后者可以继续叠日志代理。
 *
 * 参数用 Object 而不是 T，是因为 SecuredXxxService 继承原接口，真实对象通常只实现了
 * 原接口，并不是 Secured 子接口的实例；强类型 T 会把这个组合挡在编译期。
 */
public final class DynamicPermissionProxyFactory {

    /** 工具类，不需要实例。 */
    private DynamicPermissionProxyFactory() {
    }

    /** 为指定接口生成权限代理。 */
    public static <T> T createProxy(Class<T> interfaceType, Object target,
                                    PermissionCheckSupport support) {
        Objects.requireNonNull(interfaceType, "代理接口不能为空");
        Objects.requireNonNull(target, "真实对象不能为空");
        Objects.requireNonNull(support, "权限校验支持不能为空");
        if (!interfaceType.isInterface()) {
            throw new IllegalArgumentException("JDK 动态代理只能代理接口：" + interfaceType.getName());
        }

        Object proxy = Proxy.newProxyInstance(
                interfaceType.getClassLoader(),
                new Class<?>[]{interfaceType},
                new PermissionInvocationHandler(target, support));
        return interfaceType.cast(proxy);
    }
}

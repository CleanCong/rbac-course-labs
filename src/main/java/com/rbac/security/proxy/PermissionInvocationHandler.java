package com.rbac.security.proxy;

import com.rbac.security.PermissionMapping;
import com.rbac.security.PublicMethods;
import com.rbac.security.annotation.RequiresPermission;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Objects;

/**
 * 动态权限代理的 InvocationHandler。
 *
 * 代理接口是 SecuredXxxService，真实对象只实现 XxxService，所以不能直接
 * method.invoke(target, args)：method 的 declaring class 是 Secured 子接口，
 * 真实对象不是它的实例。这里先在目标对象上按同名同参数找方法，再调用。
 *
 * 权限来源：优先读 Secured 接口上的 @RequiresPermission；没有注解时查 PermissionMapping；
 * 两者都有时必须一致；两者都没有时只有公开方法可以放行，其余按配置错误处理。
 */
public final class PermissionInvocationHandler implements InvocationHandler {

    /** 真实业务对象，不能是权限代理。 */
    private final Object target;

    /** 权限校验与审计发布。 */
    private final PermissionCheckSupport support;

    /** 注入真实对象与校验支持。 */
    public PermissionInvocationHandler(Object target, PermissionCheckSupport support) {
        this.target = Objects.requireNonNull(target, "真实对象不能为空");
        this.support = Objects.requireNonNull(support, "权限校验支持不能为空");
    }

    /** 拦截一次方法调用。 */
    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        if (method.getDeclaringClass() == Object.class) {
            return invokeObjectMethod(proxy, method, args);
        }

        String serviceName = PermissionMapping.serviceName(method.getDeclaringClass());
        String methodName = method.getName();
        String permissionCode = resolvePermission(serviceName, methodName, method);
        if (permissionCode != null) {
            support.checkPermission(serviceName + "." + methodName, permissionCode);
        }

        Method targetMethod;
        try {
            targetMethod = target.getClass().getMethod(methodName, method.getParameterTypes());
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException("真实对象缺少方法：" + target.getClass().getName()
                    + "." + methodName, e);
        }

        try {
            return targetMethod.invoke(target, args);
        } catch (InvocationTargetException e) {
            // 把业务异常原样抛出去，不能包成 InvocationTargetException，
            // 否则实验三的异常分类在代理层就被破坏了。
            Throwable cause = e.getCause();
            throw cause == null ? e : cause;
        }
    }

    /** 决定本次调用所需的权限码；公开方法返回 null。 */
    private String resolvePermission(String serviceName, String methodName, Method method) {
        RequiresPermission annotation = method.getAnnotation(RequiresPermission.class);
        String mapped = PermissionMapping.lookup(serviceName, methodName);
        boolean isPublic = PublicMethods.contains(serviceName, methodName);

        if (isPublic) {
            if (annotation != null) {
                throw new IllegalStateException("公开方法不应声明权限：" + serviceName + "." + methodName);
            }
            return null;
        }
        if (annotation != null) {
            if (mapped != null && !mapped.equals(annotation.value())) {
                throw new IllegalStateException("注解与映射不一致：" + serviceName + "."
                        + methodName + "，注解 " + annotation.value() + "，映射 " + mapped);
            }
            return annotation.value();
        }
        if (mapped == null) {
            throw new IllegalStateException("方法既没有权限注解也没有映射：" + serviceName + "." + methodName);
        }
        return mapped;
    }

    /** 处理 equals、hashCode、toString，避免代理对象被当成业务对象比较时出错。 */
    private Object invokeObjectMethod(Object proxy, Method method, Object[] args) {
        switch (method.getName()) {
            case "equals":
                return proxy == args[0];
            case "hashCode":
                return System.identityHashCode(proxy);
            case "toString":
                return "PermissionProxy(" + target + ")";
            default:
                throw new IllegalStateException("不支持的 Object 方法：" + method.getName());
        }
    }
}

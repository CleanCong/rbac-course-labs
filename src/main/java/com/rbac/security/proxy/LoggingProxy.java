package com.rbac.security.proxy;

import com.rbac.model.User;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Objects;

/**
 * 通用日志代理，叠在权限代理外层。
 *
 * 只记录方法名、脱敏后的参数摘要、耗时和结果，不参与权限判断。
 * 登录密码、注册/改资料里的明文密码不能出现在日志里；User.toString 已经掩掉
 * 密码字段，但 login 的第二个参数是普通字符串，必须单独处理。
 *
 * 业务异常通过 InvocationTargetException 包装，这里拆开原样抛出，
 * 不能因为加了一层日志就把实验三的异常类型改掉。
 */
public final class LoggingProxy {

    /** 工具类，不需要实例。 */
    private LoggingProxy() {
    }

    /** 为目标对象生成日志代理。 */
    public static <T> T create(Class<T> interfaceType, T target) {
        Objects.requireNonNull(interfaceType, "代理接口不能为空");
        Objects.requireNonNull(target, "真实对象不能为空");
        Object proxy = Proxy.newProxyInstance(
                interfaceType.getClassLoader(),
                new Class<?>[]{interfaceType},
                new Handler(target));
        return interfaceType.cast(proxy);
    }

    /** 日志处理器。 */
    private static final class Handler implements InvocationHandler {

        private final Object target;

        private Handler(Object target) {
            this.target = target;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if (method.getDeclaringClass() == Object.class) {
                return invokeObjectMethod(proxy, method, args);
            }

            String endpoint = method.getName();
            String arguments = describeArguments(method.getName(), args);
            long start = System.nanoTime();
            try {
                Object result = method.invoke(target, args);
                long cost = (System.nanoTime() - start) / 1_000_000;
                System.out.println("[日志] " + endpoint + " 参数=" + arguments
                        + " 耗时=" + cost + "ms 结果=成功");
                return result;
            } catch (InvocationTargetException e) {
                long cost = (System.nanoTime() - start) / 1_000_000;
                Throwable cause = e.getCause() == null ? e : e.getCause();
                System.out.println("[日志] " + endpoint + " 参数=" + arguments
                        + " 耗时=" + cost + "ms 结果=异常("
                        + cause.getClass().getSimpleName() + ": " + cause.getMessage() + ")");
                throw cause;
            }
        }

        private Object invokeObjectMethod(Object proxy, Method method, Object[] args) {
            switch (method.getName()) {
                case "equals":
                    return proxy == args[0];
                case "hashCode":
                    return System.identityHashCode(proxy);
                case "toString":
                    return "LoggingProxy(" + target + ")";
                default:
                    throw new IllegalStateException("不支持的 Object 方法：" + method.getName());
            }
        }
    }

    /** 参数摘要，敏感字段脱敏。 */
    private static String describeArguments(String methodName, Object[] args) {
        if (args == null || args.length == 0) {
            return "[]";
        }
        if ("login".equals(methodName)) {
            return "[" + args[0] + ", ******]";
        }

        StringBuilder text = new StringBuilder("[");
        for (int i = 0; i < args.length; i++) {
            if (i > 0) {
                text.append(", ");
            }
            Object arg = args[i];
            if (arg instanceof User user) {
                // User.toString 已经把 passwordHash 与 plainPassword 掩成 ***
                text.append(user);
            } else {
                text.append(arg);
            }
        }
        return text.append(']').toString();
    }
}

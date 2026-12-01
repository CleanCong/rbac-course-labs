package com.rbac.security.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 方法级权限声明。
 *
 * 只加在 security.secured 下的接口方法上，不碰实验三原来的业务接口。
 * 动态代理从代理接口的方法上读取它；静态代理不使用注解，查 PermissionMapping，
 * 两者在 PermissionMapping 初始化时做一致性校验。
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface RequiresPermission {

    /** 调用该方法所需的权限码，取值来自 PermissionCodes。 */
    String value();
}

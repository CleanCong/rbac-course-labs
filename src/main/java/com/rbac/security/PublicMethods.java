package com.rbac.security;

import java.util.Set;

/**
 * 公开方法白名单。
 *
 * 只有明确列在这里的方法才允许不做权限校验。目前只有登录：用户还没有身份，
 * 不可能先通过权限检查再登录。白名单单独成类，是为了让“免检”成为一个需要显式修改的决定，
 * 而不是映射表漏写时的默认结果。
 */
public final class PublicMethods {

    /** 公开方法，格式为“接口简单名.方法名”。 */
    private static final Set<String> METHODS = Set.of("UserService.login");

    /** 工具类，不需要实例。 */
    private PublicMethods() {
    }

    /** 判断某个方法是否公开。 */
    public static boolean contains(String serviceName, String methodName) {
        return METHODS.contains(serviceName + "." + methodName);
    }
}

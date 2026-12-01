package com.rbac.security.exception;

import com.rbac.service.exception.PermissionDeniedException;

/**
 * 未认证访问：当前上下文没有可用的登录用户。
 *
 * 继承 PermissionDeniedException，是为了让客户端既能单独识别“未登录”，
 * 也能按实验五要求统一捕获 PermissionDeniedException。没有继承 BusinessException
 * 之外的新体系，代理层抛出的仍然是实验三那套业务异常。
 */
public class AuthenticationRequiredException extends PermissionDeniedException {

    /** 消息里写清是未登录，不要和“已登录但权限不足”混在一起。 */
    public AuthenticationRequiredException(String message) {
        super(message);
    }
}

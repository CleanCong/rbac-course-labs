package com.rbac.service.exception;

/**
 * 权限不足，操作被拒绝。
 *
 * 目前用在两处：一是给角色分配了一个权限体系里根本不存在的权限码，
 * 二是在校验阶段发现操作者不具备所需权限（预留给实验六的代理层）。
 *
 * 与 UserNotFoundException 一样，单独成类是为了让调用方能区分“查无此人”和“此人不许”，
 * 这两种情况给用户的提示完全不同。
 */
public class PermissionDeniedException extends BusinessException {

    /** 消息里说明缺的是哪个权限，不要只写“无权限”。 */
    public PermissionDeniedException(String message) {
        super(message);
    }
}

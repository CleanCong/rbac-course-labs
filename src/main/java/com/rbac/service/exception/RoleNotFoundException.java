package com.rbac.service.exception;

/**
 * 角色不存在。
 *
 * 分配业务里最常出现的失败就是这一类：界面上勾选的角色已经被别人删掉了，
 * 或者参数里的 id 拼错了。它属于业务校验的范畴，不该让外键异常直接冒到上层——
 * 那样用户看到的会是 “Cannot add or update a child row”，完全不知道该怎么办。
 */
public class RoleNotFoundException extends BusinessException {

    /** 消息里带上角色主键或角色名。 */
    public RoleNotFoundException(String message) {
        super(message);
    }
}

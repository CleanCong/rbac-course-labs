package com.rbac.service.exception;

/**
 * 用户不存在。
 *
 * 单独一个类型而不是统一抛 BusinessException，是为了让上层能区分“找不到人”和“人找到了但密码错”。
 * 前者应该提示注册或检查用户名，后者只提示重试密码；如果都是一种异常，上层只能去解析消息文本，
 * 一旦文案调整就全线失效。
 */
public class UserNotFoundException extends BusinessException {

    /** 消息里一般带上查询用的用户名或主键，便于定位。 */
    public UserNotFoundException(String message) {
        super(message);
    }
}

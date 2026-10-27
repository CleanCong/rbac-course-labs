package com.rbac.service;

import com.rbac.model.User;

import java.util.List;

/**
 * 业务逻辑层契约。本实验按手册要求只定义接口，实现留给后续实验。
 * 方法签名里不出现任何数据库概念，实现时只依赖 DAO 接口。
 */
public interface RbacService {

    /** 注册用户：校验用户名与邮箱唯一、口令哈希后落库，返回带主键的实体。 */
    User register(String username, String rawPassword, String email);

    /** 给用户授予角色；重复授权返回 false，不视为错误。 */
    boolean assignRole(long userId, long roleId);

    /** 用户拥有的全部权限码，跨四表关联并去重。 */
    List<String> listPermissionCodes(long userId);
}

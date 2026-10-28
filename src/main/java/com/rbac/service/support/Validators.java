package com.rbac.service.support;

import com.rbac.service.exception.BusinessException;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * 业务参数校验。
 *
 * 手册 4.2 把校验分了三层，这里只负责业务层那一层：格式与长度在进入业务规则之前先挡住，
 * 真正涉及数据的约束（用户名是否已被占用、角色是否存在）放在各自的 Service 里做，
 * 因为它们要查库，不属于“纯格式判断”。
 *
 * 所有方法失败时抛 BusinessException，消息直接写给人看。之所以不返回 boolean 让调用方自己抛，
 * 是因为那样每处都要写 if + new，很容易漏掉一两处，而漏掉的那处通常正是出问题的地方。
 */
public final class Validators {

    /** 登录名允许的字符集：字母、数字与下划线。中文名不适合做登录名，邮箱式的名字另有字段。 */
    private static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9_]{3,50}$");

    /** 邮箱只做形状校验，不验证域名是否真实存在——那需要发信，超出业务层职责。 */
    private static final Pattern EMAIL = Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    /** BCrypt 只看前 72 字节，超出的部分会被静默丢弃，导致“长密码的后半段不起作用”。 */
    private static final int PASSWORD_MAX_BYTES = 72;

    /** 口令最短长度。6 位是课程作业的取值，真实系统应结合强度策略另行要求。 */
    private static final int PASSWORD_MIN_LENGTH = 6;

    /** 工具类，不需要实例。 */
    private Validators() {
    }

    /** 必填文本：null、空串、全空白都不接受。返回去掉首尾空白后的值，供后续直接使用。 */
    public static String requireText(String value, String field) {
        if (value == null || value.trim().isEmpty()) {
            throw new BusinessException(field + "不能为空");
        }
        return value.trim();
    }

    /** 长度上限。超长在数据库那里也会被拦，但那时报的是数据截断，用户看不出是哪个字段的问题。 */
    public static String requireMaxLength(String value, int max, String field) {
        if (value != null && value.length() > max) {
            throw new BusinessException(field + "长度不能超过 " + max + " 个字符");
        }
        return value;
    }

    /** 校验并返回登录名。规则集中在这里，注册与改名走同一套，不会出现两处标准不一致。 */
    public static String requireUsername(String username) {
        String value = requireText(username, "用户名");
        if (!USERNAME.matcher(value).matches()) {
            throw new BusinessException("用户名只能由 3 到 50 位的字母、数字或下划线组成");
        }
        return value;
    }

    /** 校验明文口令。只校验长度，不限制字符种类，避免把“必须含特殊字符”这类策略写死在业务层。 */
    public static String requirePassword(String rawPassword) {
        String value = requireText(rawPassword, "密码");
        if (value.length() < PASSWORD_MIN_LENGTH) {
            throw new BusinessException("密码长度不能少于 " + PASSWORD_MIN_LENGTH + " 位");
        }
        if (value.getBytes(StandardCharsets.UTF_8).length > PASSWORD_MAX_BYTES) {
            throw new BusinessException("密码过长，请控制在 " + PASSWORD_MAX_BYTES + " 字节以内");
        }
        return value;
    }

    /** 校验邮箱格式，返回原值。 */
    public static String requireEmail(String email) {
        String value = requireText(email, "邮箱");
        if (!EMAIL.matcher(value).matches()) {
            throw new BusinessException("邮箱格式不正确：" + value);
        }
        return value;
    }

    /** 校验主键。0 与负数都不是合法主键，提前拦住可以避免一次无意义的查询。 */
    public static long requireId(Long id, String field) {
        if (id == null) {
            throw new BusinessException(field + "不能为空");
        }
        if (id <= 0) {
            throw new BusinessException(field + "不合法：" + id);
        }
        return id;
    }

    /** 分页参数校验。页码从 1 开始，页大小限制在 1 到 200 之间，防止一次拉出整张表。 */
    public static void requirePage(int page, int size) {
        if (page < 1) {
            throw new BusinessException("页码从 1 开始，当前为 " + page);
        }
        if (size < 1 || size > 200) {
            throw new BusinessException("每页条数应在 1 到 200 之间，当前为 " + size);
        }
    }
}

package com.rbac.dao.impl;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * 时间列的文本格式约定：两族都以 yyyy-MM-dd HH:mm:ss 存取，精度到秒，不做时区换算。
 *
 * 之所以定这个格式，是因为三个坑同时存在：
 * MySQL 的 DATETIME 不带精度时只存到秒，写入带毫秒的值会被截断；
 * SQLite 没有日期类型，只能存字符串，默认会带毫秒；
 * 两库的 CURRENT_TIMESTAMP 时区语义不同，MySQL 用会话时区，SQLite 用 UTC，会差 8 小时。
 * 统一成“应用生成、精度到秒、纯文本传输”之后，这三个差异都不再影响比对结果。
 */
public final class Timestamps {

    public static final DateTimeFormatter FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 工具类，不需要实例。 */
    private Timestamps() {
    }

    /** 应用层生成的时间转成待绑定文本，null 原样返回，避免把“没有值”变成空字符串。 */
    public static String toText(LocalDateTime value) {
        return value == null ? null : value.format(FORMAT);
    }

    /**
     * 文本转回时间。SQLite 的时间列读出来是字符串，需要在这里还原成对象。
     *
     * 超长的情况截掉前 19 个字符，是因为手工改库或旧数据可能带毫秒或时区后缀，
     * 能救就救；实在认不出的格式抛 IllegalArgumentException，
     * 由上层包装成“数据映射失败”，与“查询失败”区分开。
     */
    public static LocalDateTime fromText(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            return LocalDateTime.parse(trimmed.length() > 19 ? trimmed.substring(0, 19) : trimmed, FORMAT);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("create_time 不是 yyyy-MM-dd HH:mm:ss 格式：" + text, e);
        }
    }
}

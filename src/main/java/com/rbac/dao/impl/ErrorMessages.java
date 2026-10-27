package com.rbac.dao.impl;

import java.sql.SQLException;

/**
 * 从驱动错误消息里抠约束名的小工具。
 *
 * 两族的消息格式不同，但“找标记、取片段”这类操作是共性的，可以共用；
 * 具体找什么标记，仍然由各族的翻译器决定，这个类不判断任何一族的关键字。
 */
public final class ErrorMessages {

    /** 工具类，不需要实例。 */
    private ErrorMessages() {
    }

    /** 取异常消息，null 统一成空串，省掉调用方每次判空。 */
    public static String text(SQLException error) {
        String message = error.getMessage();
        return message == null ? "" : message;
    }

    /** 取标记之后、下一个终止符之前的内容，找不到返回 null。 */
    public static String between(String text, String from, String to) {
        int start = text.indexOf(from);
        if (start < 0) {
            return null;
        }
        start += from.length();
        int end = text.indexOf(to, start);
        return end < 0 ? null : text.substring(start, end);
    }

    /** 取标记之后的全部内容并去掉空白，找不到返回 null。 */
    public static String after(String text, String marker) {
        int start = text.indexOf(marker);
        if (start < 0) {
            return null;
        }
        String rest = text.substring(start + marker.length()).trim();
        return rest.isEmpty() ? null : rest;
    }

    /**
     * 取最后一段。MySQL 的报错里约束名形如 表名.约束名，
     * 只保留点后面的部分，才能和设计文档里的命名对上。
     */
    public static String lastSegment(String text, char separator) {
        if (text == null) {
            return null;
        }
        int index = text.lastIndexOf(separator);
        return index < 0 ? text : text.substring(index + 1);
    }
}

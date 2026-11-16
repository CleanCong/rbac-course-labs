package com.rbac.event.support;

import java.util.Map;

/**
 * 事件详情的文本编码。
 *
 * 审计表的 details 是一列 TEXT，不能直接存 Map。格式定成 k=v，多条用分号隔开，
 * 例如：reason=密码错误; username=alice。这样直接用 SQL 查询也能看懂，
 * 不需要为了审计再引入 JSON 库。
 *
 * 转义只处理四个字符：反斜杠、分号、等号、换行。它们会破坏“键值对”的边界，
 * 值里出现时必须先转义。不做解码是有意的：本期只写不读，等真的要做事件重放，
 * 再补一个 decode 并加往返测试，避免现在写一半没人用。
 */
public final class EventDetails {

    /** 工具类，不需要实例。 */
    private EventDetails() {
    }

    /** 把详情 Map 编成一行文本。空 Map 返回空串。 */
    public static String encode(Map<String, Object> details) {
        if (details == null || details.isEmpty()) {
            return "";
        }
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, Object> entry : details.entrySet()) {
            if (text.length() > 0) {
                text.append(';');
            }
            text.append(escape(entry.getKey()))
                    .append('=')
                    .append(escape(format(entry.getValue())));
        }
        return text.toString();
    }

    /** 值转文本。集合按逗号拼接，null 写成 null，其余走 String.valueOf。 */
    private static String format(Object value) {
        if (value == null) {
            return "null";
        }
        if (value instanceof Iterable<?> iterable) {
            StringBuilder joined = new StringBuilder();
            for (Object element : iterable) {
                if (joined.length() > 0) {
                    joined.append(',');
                }
                joined.append(element);
            }
            return joined.toString();
        }
        return String.valueOf(value);
    }

    /** 转义会破坏键值对边界的字符。反斜杠要先处理，否则会把后面补的转义符再转一次。 */
    private static String escape(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("\\", "\\\\")
                .replace(";", "\\;")
                .replace("=", "\\=")
                .replace("\r", "\\r")
                .replace("\n", "\\n");
    }
}

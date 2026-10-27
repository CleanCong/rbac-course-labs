package com.rbac.init;

import com.rbac.exception.SchemaException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 从 classpath 读取初始化脚本，并按分号切分为单条语句。
 *
 * 只做文本结构处理，不含任何方言判断，因此可以被两族实现共用。
 *
 * 之所以要自己切分，是因为 SQLite 的驱动不支持一次执行多条语句，
 * 只能逐条执行；而逐条执行就必须先切分。切分本身有两个坑：
 * 注释里的分号、字符串常量里的分号。这里的做法是分别跳过，
 * 但代价是脚本里不能写反斜杠转义，需要字面单引号时写成两个单引号，
 * 这条约定写在设计文档里，属于“用约定换简单”，不是通用实现。
 */
public final class SqlScript {

    /** 工具类，不需要实例。 */
    private SqlScript() {
    }

    /** 读资源文件，自动去掉 UTF-8 BOM，否则第一条语句会莫名报语法错。 */
    public static String read(String resourcePath) {
        try (InputStream in = SqlScript.class.getClassLoader().getResourceAsStream(resourcePath)) {
            if (in == null) {
                throw new SchemaException("classpath 下找不到初始化脚本：" + resourcePath
                        + "，请确认它在 src/main/resources 下并已随构建复制到 classpath");
            }
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            return text.isEmpty() || text.charAt(0) != '\uFEFF' ? text : text.substring(1);
        } catch (IOException e) {
            throw new SchemaException("读取初始化脚本失败：" + resourcePath, e);
        }
    }

    /**
     * 按分号切分，跳过行注释、块注释与字符串字面量内部的分号。
     * 约定：脚本内不用反斜杠转义，需要单引号时写成两个单引号。
     */
    public static List<String> split(String script) {
        List<String> statements = new ArrayList<>();
        if (script == null || script.isEmpty()) {
            return statements;
        }
        StringBuilder current = new StringBuilder();
        int length = script.length();
        int i = 0;
        while (i < length) {
            char c = script.charAt(i);
            // 行注释：SQL 标准要求 -- 之后是空白或行尾，避免误伤 a--b 这种表达式
            if (c == '-' && i + 1 < length && script.charAt(i + 1) == '-'
                    && (i + 2 >= length || Character.isWhitespace(script.charAt(i + 2)))) {
                while (i < length && script.charAt(i) != '\n') {
                    i++;
                }
                continue;
            }
            // 块注释整段丢弃；脚本里若出现 MySQL 的版本条件注释 /*! ... */，这里也会被丢弃
            if (c == '/' && i + 1 < length && script.charAt(i + 1) == '*') {
                i += 2;
                while (i + 1 < length && !(script.charAt(i) == '*' && script.charAt(i + 1) == '/')) {
                    i++;
                }
                i = Math.min(i + 2, length);
                continue;
            }
            if (c == '\'' || c == '"') {
                int end = skipQuoted(script, i, c);
                current.append(script, i, end);
                i = end;
                continue;
            }
            if (c == ';') {
                addIfNotBlank(statements, current);
                current.setLength(0);
                i++;
                continue;
            }
            current.append(c);
            i++;
        }
        addIfNotBlank(statements, current);
        return statements;
    }

    /** 返回闭合引号之后的位置；引号未闭合时返回末尾，交给数据库报语法错。 */
    private static int skipQuoted(String script, int start, char quote) {
        int i = start + 1;
        int length = script.length();
        while (i < length) {
            char c = script.charAt(i);
            if (c == quote) {
                // 两个连续引号表示一个字面引号，不是结束
                if (i + 1 < length && script.charAt(i + 1) == quote) {
                    i += 2;
                    continue;
                }
                return i + 1;
            }
            i++;
        }
        return length;
    }

    /** 只收非空语句，脚本里的多余分号与结尾换行不会变成空语句。 */
    private static void addIfNotBlank(List<String> statements, StringBuilder current) {
        String sql = current.toString().trim();
        if (!sql.isEmpty()) {
            statements.add(sql);
        }
    }
}

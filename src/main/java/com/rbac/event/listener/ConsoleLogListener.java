package com.rbac.event.listener;

import com.rbac.event.BusinessEvent;
import com.rbac.pattern.observer.BusinessEventListener;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * 控制台日志监听器：把事件打到标准输出，开发调试用。
 *
 * 它不写库、不依赖任何 DAO，是最轻的一个监听器，也最适合用来演示
 * “动态注册与注销”——注册后能看到输出，注销后立刻消失。
 */
public final class ConsoleLogListener implements BusinessEventListener {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 打印一行事件摘要。输出失败只影响这一行，不让异常冒出去。 */
    @Override
    public void onEvent(BusinessEvent event) {
        if (event == null) {
            return;
        }
        try {
            String time = TIME.format(LocalDateTime.ofInstant(
                    Instant.ofEpochMilli(event.getTimestamp()), ZoneId.systemDefault()));
            System.out.println("[事件] " + event.getEventType()
                    + "  " + time
                    + "  操作人=" + event.getOperatorName()
                    + (event.getOperatorId() == null ? "" : "(" + event.getOperatorId() + ")")
                    + "  详情=" + event.getDetails());
        } catch (Exception e) {
            System.err.println("[ConsoleLogListener] 输出失败：" + e.getMessage());
        }
    }
}

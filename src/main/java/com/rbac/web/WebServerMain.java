package com.rbac.web;

import com.rbac.demo.Assembly;

/**
 * 实验六后端入口。
 *
 * 用法：java -cp "target/classes;target/lib/*" com.rbac.web.WebServerMain sqlite 8080
 * 默认端口 8080；启动时重建表与种子数据，保证演示账号和密码是已知的。
 * 加上 --keep 可以保留现有数据（调试时用）。
 */
public final class WebServerMain {

    private WebServerMain() {
    }

    public static void main(String[] args) {
        String family = args.length > 0 ? args[0] : null;
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 8080;
        boolean reset = args.length < 3 || !"--keep".equalsIgnoreCase(args[2]);

        if (family != null && !family.isBlank()) {
            System.setProperty("db.current", family);
        }

        Assembly assembly = Assembly.bootstrap();
        if (reset) {
            assembly.resetSchema();
        }
        System.out.println("数据库族：" + assembly.currentFamily()
                + (reset ? "（已重建表与种子数据）" : "（保留现有数据）"));
        System.out.println("演示账号：admin / password，alice / password，bob（禁用）");

        ApiServer server = new ApiServer(assembly, port);
        server.start();
        System.out.println("RBAC API 已启动：http://127.0.0.1:" + port + "/api");
        System.out.println("按 Ctrl+C 停止。");

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            System.out.println("正在关闭 ...");
            server.stop();
            assembly.close();
        }));

        try {
            Thread.currentThread().join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}

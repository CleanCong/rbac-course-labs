package com.rbac;

import com.rbac.event.BusinessEvent;
import com.rbac.event.EventTypes;
import com.rbac.event.UserLoginEvent;
import com.rbac.pattern.observer.AsyncEventSubject;
import com.rbac.pattern.observer.BusinessEventListener;
import com.rbac.pattern.observer.BusinessEventSubject;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * 异步通知校验。
 *
 * 用法：AsyncObserverTest，不需要数据库。
 * 验四件事：业务线程不等监听器、flush 之后监听器确实跑完、异常仍然被隔离、
 * 注销之后不再收到事件。时间断言留了余量，避免机器慢时误报。
 */
public final class AsyncObserverTest {

    private static int failed;

    private AsyncObserverTest() {
    }

    public static void main(String[] args) {
        System.out.println("=== 异步事件通知校验 ===");

        BusinessEventSubject inner = new BusinessEventSubject();
        CountingListener counter = new CountingListener();
        SlowListener slow = new SlowListener(400);
        inner.registerListener(counter);
        inner.registerListener(slow);

        AsyncEventSubject async = new AsyncEventSubject(inner, 32);
        try {
            // 入队应当立刻返回，不应该等慢监听器
            long start = System.nanoTime();
            async.notifyListeners(new UserLoginEvent(EventTypes.LOGIN_SUCCESS, "async", 1L, "tester"));
            long enqueueMillis = (System.nanoTime() - start) / 1_000_000;
            check("notifyListeners 立即返回（" + enqueueMillis + "ms）", enqueueMillis < 250);
            check("此时慢监听器还没执行完", slow.count() == 0);

            async.flush();
            long totalMillis = (System.nanoTime() - start) / 1_000_000;
            check("flush 后监听器已执行", counter.count(EventTypes.LOGIN_SUCCESS) == 1);
            check("慢监听器也执行了", slow.count() == 1);
            check("总耗时包含慢监听器的 400ms（" + totalMillis + "ms）", totalMillis >= 350);

            // 异常隔离：故障监听器抛出后，其他监听器仍然收到事件
            inner.registerListener(event -> {
                throw new IllegalStateException("模拟异步监听器异常");
            });
            async.notifyListeners(new UserLoginEvent(EventTypes.LOGIN_FAILURE, "async", 1L, "tester"));
            async.flush();
            check("异步异常不影响其他监听器", counter.count(EventTypes.LOGIN_FAILURE) == 1);

            // 注销后不再投递
            async.unregisterListener(counter);
            async.notifyListeners(new UserLoginEvent(EventTypes.LOGIN_SUCCESS, "async", 1L, "tester"));
            async.flush();
            check("注销后计数不再增长", counter.count(EventTypes.LOGIN_SUCCESS) == 1);
        } finally {
            async.close();
        }

        // 关闭后退回同步通知，不抛异常也不丢事件
        CountingListener afterClose = new CountingListener();
        inner.registerListener(afterClose);
        async.notifyListeners(new UserLoginEvent(EventTypes.LOGIN_SUCCESS, "async", 1L, "tester"));
        check("关闭后退回同步通知", afterClose.count(EventTypes.LOGIN_SUCCESS) == 1);

        System.out.println(failed == 0 ? "\n全部通过" : "\n失败 " + failed + " 项");
        if (failed > 0) {
            System.exit(1);
        }
    }

    /** 记录事件数量的监听器。 */
    private static final class CountingListener implements BusinessEventListener {

        private final AtomicInteger success = new AtomicInteger();
        private final AtomicInteger failure = new AtomicInteger();

        @Override
        public void onEvent(BusinessEvent event) {
            if (EventTypes.LOGIN_SUCCESS.equals(event.getEventType())) {
                success.incrementAndGet();
            } else if (EventTypes.LOGIN_FAILURE.equals(event.getEventType())) {
                failure.incrementAndGet();
            }
        }

        private int count(String type) {
            return EventTypes.LOGIN_SUCCESS.equals(type) ? success.get() : failure.get();
        }
    }

    /** 故意睡一会儿的监听器，用来证明业务线程没有等它。 */
    private static final class SlowListener implements BusinessEventListener {

        private final long sleepMillis;
        private final AtomicInteger count = new AtomicInteger();

        private SlowListener(long sleepMillis) {
            this.sleepMillis = sleepMillis;
        }

        @Override
        public void onEvent(BusinessEvent event) {
            try {
                Thread.sleep(sleepMillis);
                count.incrementAndGet();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }

        private int count() {
            return count.get();
        }
    }

    /** 单条断言，失败累计不中断。 */
    private static void check(String name, boolean ok) {
        if (!ok) {
            failed++;
        }
        System.out.println((ok ? "[通过] " : "[失败] ") + name);
    }
}

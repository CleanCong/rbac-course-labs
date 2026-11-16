package com.rbac.pattern.observer;

import com.rbac.event.BusinessEvent;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 异步事件主题，装饰同步主题，业务代码不需要改一行。
 *
 * 通知时只把任务放进队列就返回，监听器由单独的工作线程执行。单线程是刻意的：
 * 事件按提交顺序处理，监听器之间也保持原有顺序；换成多线程会快，但顺序就没了，
 * 告警计数、审计先后都会变得不可预测。
 *
 * 队列有界，满了走 CallerRunsPolicy：让调用方自己跑一次通知。这样宁可拖慢业务，
 * 也不静默丢事件——审计场景里丢一条比慢一点严重得多。
 *
 * “异步”不等于“可靠”：进程崩溃时队列里没跑完的任务会丢。要做到不丢，
 * 得用事务性发件箱加 MQ，这里只演示通知解耦。
 */
public final class AsyncEventSubject implements EventSubject, AutoCloseable {

    /** 被装饰的同步主题，监听器仍然登记在它身上。 */
    private final EventSubject delegate;

    /** 单线程池，保证事件与监听器的处理顺序。 */
    private final ThreadPoolExecutor pool;

    /** 默认队列容量，按一次演示的事件量留足余量。 */
    public static final int DEFAULT_QUEUE_CAPACITY = 256;

    /** 用默认容量包装一个同步主题。 */
    public AsyncEventSubject(EventSubject delegate) {
        this(delegate, DEFAULT_QUEUE_CAPACITY);
    }

    /** 指定队列容量，测试里可以传一个很小的值观察拒绝策略。 */
    public AsyncEventSubject(EventSubject delegate, int queueCapacity) {
        if (delegate == null) {
            throw new IllegalArgumentException("被装饰的主题不能为空");
        }
        if (queueCapacity <= 0) {
            throw new IllegalArgumentException("队列容量必须大于 0：" + queueCapacity);
        }
        this.delegate = delegate;
        this.pool = new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(queueCapacity),
                runnable -> {
                    Thread thread = new Thread(runnable, "rbac-event-notify");
                    // 非守护线程：主线程结束时队列里的任务还要跑完，不能让 JVM 先退
                    thread.setDaemon(false);
                    return thread;
                },
                new ThreadPoolExecutor.CallerRunsPolicy());
    }

    /** 登记监听器，直接转给同步主题。 */
    @Override
    public void registerListener(BusinessEventListener listener) {
        delegate.registerListener(listener);
    }

    /** 注销监听器，直接转给同步主题。 */
    @Override
    public void unregisterListener(BusinessEventListener listener) {
        delegate.unregisterListener(listener);
    }

    /** 把整批通知作为一个任务入队，业务线程只付入队的代价。 */
    @Override
    public void notifyListeners(BusinessEvent event) {
        if (event == null) {
            return;
        }
        // 池关闭后 CallerRunsPolicy 会静默丢弃任务，所以这里必须先判断，
        // 否则“关闭后退回同步通知”只是一句空话，事件会悄悄消失。
        if (pool.isShutdown()) {
            delegate.notifyListeners(event);
            return;
        }
        try {
            pool.execute(() -> delegate.notifyListeners(event));
        } catch (RejectedExecutionException e) {
            // 池刚好在这两步之间关闭时兜底：退回同步通知，至少不丢这一条
            delegate.notifyListeners(event);
        }
    }

    /**
     * 等队列排空。演示和测试在断言审计结果之前必须调用，
     * 否则会出现“业务已经返回、审计还没写进去”的竞态。
     */
    public void flush() {
        if (pool.isShutdown()) {
            return;
        }
        try {
            pool.submit(() -> {
                // 空任务，只用来排队到队尾
            }).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("等待事件队列排空时被中断", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("等待事件队列排空失败", e);
        }
    }

    /** 关闭线程池，先等在跑的任务结束，超时再强制停。 */
    @Override
    public void close() {
        pool.shutdown();
        try {
            if (!pool.awaitTermination(5, TimeUnit.SECONDS)) {
                pool.shutdownNow();
            }
        } catch (InterruptedException e) {
            pool.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}

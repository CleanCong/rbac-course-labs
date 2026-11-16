package com.rbac.pattern.observer;

import com.rbac.event.BusinessEvent;

import java.util.concurrent.CopyOnWriteArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 同步事件主题，观察者模式里的 ConcreteSubject。
 *
 * 监听器列表用 CopyOnWriteArrayList：通知远多于注册/注销，读多写少，
 * 复制一份快照去遍历，既不用加锁，也不会因为通知过程中有人注销而抛并发修改异常。
 *
 * 每个监听器单独 try-catch。一个监听器失败不能影响后面的监听器，更不能影响业务方法。
 * 异常只记日志、不往外抛——监听器是旁路，不是业务的一部分。
 */
public final class BusinessEventSubject implements EventSubject {

    private static final Logger LOG = Logger.getLogger(BusinessEventSubject.class.getName());

    /** 监听器列表。写时复制，遍历时不需要额外同步。 */
    private final CopyOnWriteArrayList<BusinessEventListener> listeners = new CopyOnWriteArrayList<>();

    /** 登记监听器。null 直接忽略，重复实例只保留一份。 */
    @Override
    public void registerListener(BusinessEventListener listener) {
        if (listener != null) {
            listeners.addIfAbsent(listener);
        }
    }

    /** 注销监听器。没登记过时什么也不做。 */
    @Override
    public void unregisterListener(BusinessEventListener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    /** 同步通知所有监听器，逐个隔离异常。 */
    @Override
    public void notifyListeners(BusinessEvent event) {
        if (event == null) {
            return;
        }
        for (BusinessEventListener listener : listeners) {
            try {
                listener.onEvent(event);
            } catch (Exception e) {
                LOG.log(Level.WARNING, "监听器 " + listener.getClass().getSimpleName()
                        + " 处理事件 " + event.getEventType() + " 失败", e);
            }
        }
    }

    /** 当前登记的监听器数量，演示与测试用。 */
    public int listenerCount() {
        return listeners.size();
    }
}

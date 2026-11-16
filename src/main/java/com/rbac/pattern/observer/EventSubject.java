package com.rbac.pattern.observer;

import com.rbac.event.BusinessEvent;

/**
 * 事件主题接口，观察者模式里的 Subject。
 *
 * 只声明三件事：登记、注销、通知。主题不知道监听器具体是谁，也不关心它们做了什么，
 * 这样新增一种监听器不需要改主题，符合开闭原则。
 */
public interface EventSubject {

    /** 登记一个监听器。重复登记同一个实例只保留一份。 */
    void registerListener(BusinessEventListener listener);

    /** 注销一个监听器。没登记过时静默返回，不报错。 */
    void unregisterListener(BusinessEventListener listener);

    /** 把事件通知给当前所有监听器。 */
    void notifyListeners(BusinessEvent event);
}

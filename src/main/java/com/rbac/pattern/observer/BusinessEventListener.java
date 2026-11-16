package com.rbac.pattern.observer;

import com.rbac.event.BusinessEvent;

/**
 * 业务事件监听器，观察者模式里的 Observer。
 *
 * 只有一个方法，参数是完整的事件对象。这是推模型：主题把事件推给监听器，
 * 监听器不需要再回查业务对象。代价是事件里可能带一些某个监听器用不到的字段，
 * 但换来的是监听器实现简单、职责清晰。
 */
public interface BusinessEventListener {

    /** 处理一个事件。实现方必须自己兜住异常，不能让它冒到主题或业务线程。 */
    void onEvent(BusinessEvent event);
}

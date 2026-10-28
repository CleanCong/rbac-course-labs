/**
 * 业务逻辑层的实现。
 *
 * 三个实现类的共同点：构造器注入依赖、入口处集中校验、把持久化异常翻译成业务异常、
 * 需要原子性的地方交给 TransactionTemplate。没有共同基类，因为除了这些写法上的约定，
 * 它们之间没有可复用的逻辑——硬抽一个 AbstractService 只会多一层没有内容的继承。
 */
package com.rbac.service.impl;

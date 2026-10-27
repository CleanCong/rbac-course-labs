package com.rbac.exception;

/**
 * 统一异常体系。
 *
 * 根类型是 PersistenceException，下面按失败原因分成若干子类，上层只需 catch 根类型，
 * 就能处理全部数据访问错误，而且不必 import 任何 java.sql 的东西，这就是“统一”的含义。
 *
 * 刻意继承非受检异常：如果继承 Exception，DAO 接口的每个方法都得声明 throws，
 * 等于把 SQLException 的传染性换个名字保留下来，上层也只能写 try-catch 空壳。
 * 代价是编译器不再提醒，所以演示入口做了一次顶层兜底。
 *
 * 分类只按一个维度，即失败原因。不要同时引入“按严重程度”这类维度，
 * 否则 catch 时会出现两个维度交叉、不知道按哪条线判断的问题。
 */

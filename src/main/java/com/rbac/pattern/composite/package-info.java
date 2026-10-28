/**
 * 组合模式：权限树。
 *
 * 只有三个类型，职责很窄——把一张平铺的权限表组织成“资源 → 具体权限”的层次，
 * 并让调用方用同一套方法处理单个权限和整组权限。
 *
 * 这里没有给 permissions 表加 parent_code 列，父子关系是从 resource 列推导的：
 * user:add 属于 user，于是 user 成为容器、user:add 成为叶子。
 * 对 RBAC 常见的两层结构来说这已经够用，代价是没法表达三层以上的自定义分组，
 * 那一部分属于实验二的组合模式权限树，本实验没有展开。
 */
package com.rbac.pattern.composite;

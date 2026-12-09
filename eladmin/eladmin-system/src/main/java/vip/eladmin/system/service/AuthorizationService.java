/*
 *  Copyright 2019-2025 Zheng Jie
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 */
package vip.eladmin.system.service;

import vip.eladmin.system.model.entity.Role;
import vip.eladmin.system.model.entity.User;
import vip.eladmin.common.model.ActionDataScope;
import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * 统一授权与数据范围决策服务（首版实时计算，不跨请求缓存）
 */
public interface AuthorizationService {

    /**
     * 获取当前登录操作人
     */
    User getCurrentOperator();

    /**
     * 判断是否为超级管理员
     */
    boolean isAdmin(User operator);

    /**
     * 判断指定角色集合中是否包含超级管理员角色（{@code super_admin}）
     */
    boolean isAdminRoles(Collection<Role> roles);

    /**
     * 校验当前操作人必须为超级管理员（用于角色、菜单定义与规则维护）
     */
    void requireAdmin(User operator);

    /**
     * 判断操作人是否拥有指定功能权限码
     */
    boolean hasPermission(User operator, String permission);

    /**
     * 按「操作人 + 操作权限码」实时解析有效数据范围
     */
    ActionDataScope resolveScope(User operator, String permission);

    /**
     * 获取操作人可分配/可管理的目标角色 ID 集合
     */
    Set<Long> getAssignableRoleIds(User operator);

    /**
     * 获取操作人可分配的目标角色列表（供前端分配角色下拉使用）
     */
    List<Role> getAssignableRoles(User operator);

    /**
     * 展开指定部门及其全部下属子部门 ID（包含自身）
     */
    Set<Long> expandDeptAndChildren(Long rootDeptId);

    /**
     * 校验新增用户权限与初始角色白名单
     */
    void checkUserCreate(User operator, User newUser);

    /**
     * 校验编辑用户资料与调部门权限
     */
    void checkUserUpdate(User operator, User existingTarget, List<Role> existingTargetRoles, User updatedUser);

    /**
     * 校验独立分配角色权限与目标角色白名单
     */
    void checkUserAssignRoles(User operator, User existingTarget, List<Role> existingTargetRoles, Set<Long> newRoleIds);

    /**
     * 校验批量删除用户权限
     */
    void checkUserDelete(User operator, List<User> targets);

    /**
     * 校验批量重置密码权限
     */
    void checkUserResetPwd(User operator, List<User> targets);

    /**
     * 批量填充用户列表上的行级操作能力标记（供前端精确控权）
     */
    void populateUserActionFlags(User operator, List<User> users);
}

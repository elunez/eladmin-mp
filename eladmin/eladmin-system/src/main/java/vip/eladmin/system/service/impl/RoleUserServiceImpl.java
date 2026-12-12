/*
 *  Copyright 2019-2026 Zheng Jie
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
package vip.eladmin.system.service.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vip.eladmin.common.constant.CacheKey;
import vip.eladmin.common.constant.ElConstant;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.model.ActionDataScope;
import vip.eladmin.common.model.PageResult;
import vip.eladmin.common.utils.PageUtil;
import vip.eladmin.common.utils.RedisUtils;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.system.auth.service.UserCacheManager;
import vip.eladmin.system.mapper.RoleMapper;
import vip.eladmin.system.mapper.UserMapper;
import vip.eladmin.system.mapper.UserRoleMapper;
import vip.eladmin.system.model.entity.Role;
import vip.eladmin.system.model.entity.User;
import vip.eladmin.system.model.query.RoleUserQueryCriteria;
import vip.eladmin.system.model.resp.RoleUserVo;
import vip.eladmin.system.service.AuthorizationService;
import vip.eladmin.system.service.DataScopePermissions;
import vip.eladmin.system.service.RoleUserService;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 角色用户反查与批量授权服务实现
 *
 * @author Zheng Jie
 * @date 2026-12-11
 */
@Service
@RequiredArgsConstructor
public class RoleUserServiceImpl implements RoleUserService {

    private static final int MAX_PAGE_SIZE = 200;

    private final RoleMapper roleMapper;
    private final UserMapper userMapper;
    private final UserRoleMapper userRoleMapper;
    private final AuthorizationService authorizationService;
    private final RedisUtils redisUtils;
    private final UserCacheManager userCacheManager;

    @Override
    public PageResult<RoleUserVo> queryAllocatedUsers(Long roleId, RoleUserQueryCriteria criteria) {
        Role role = requireRole(roleId);
        RoleUserQueryCriteria safeCriteria = normalizeCriteria(criteria);
        User operator = authorizationService.getCurrentOperator();
        boolean isAdmin = authorizationService.isAdmin(operator);

        ActionDataScope viewScope = resolveAllocatedViewScope(operator, isAdmin);
        if (viewScope.isDenied()) {
            return PageUtil.noData();
        }

        long offset = (long) (safeCriteria.getPage() - 1) * safeCriteria.getSize();
        Long total = userMapper.countAllocatedUsersByRole(roleId, safeCriteria, viewScope);
        if (total == null || total <= 0L) {
            return PageUtil.noData();
        }
        List<User> users = userMapper.findAllocatedUsersByRole(
                roleId, safeCriteria, viewScope, offset, safeCriteria.getSize());
        if (users == null || users.isEmpty()) {
            return PageUtil.toPage(Collections.emptyList(), total);
        }

        boolean hasAssignPerm = isAdmin || authorizationService.hasPermission(operator, DataScopePermissions.USER_ASSIGN_ROLE);
        ActionDataScope assignScope = isAdmin
                ? ActionDataScope.all(DataScopePermissions.USER_ASSIGN_ROLE, operator.getId(), operator.getUsername())
                : authorizationService.resolveScope(operator, DataScopePermissions.USER_ASSIGN_ROLE);
        Set<Long> assignableRoleIds = isAdmin
                ? Collections.emptySet()
                : authorizationService.getAssignableRoleIds(operator);
        boolean isSuperAdminRole = Role.isSuperAdminCode(role.getCode());
        int enabledSuperAdminCount = isSuperAdminRole
                ? userMapper.countEnabledByRoleCode(ElConstant.SUPER_ADMIN_ROLE)
                : Integer.MAX_VALUE;
        Map<Long, List<RoleSummary>> userRolesMap = loadUserRoleSummaries(users);

        List<RoleUserVo> result = new ArrayList<>(users.size());
        for (User user : users) {
            RoleUserVo vo = toBaseVo(user);
            applyCancelActionFlag(vo, user, role, operator, isAdmin, hasAssignPerm,
                    assignScope, assignableRoleIds, isSuperAdminRole, enabledSuperAdminCount, userRolesMap);
            result.add(vo);
        }
        return PageUtil.toPage(result, total);
    }

    @Override
    public PageResult<RoleUserVo> queryUnallocatedUsers(Long roleId, RoleUserQueryCriteria criteria) {
        Role role = requireRole(roleId);
        RoleUserQueryCriteria safeCriteria = normalizeCriteria(criteria);
        User operator = authorizationService.getCurrentOperator();
        boolean isAdmin = authorizationService.isAdmin(operator);

        Set<Long> assignableRoleIds = Collections.emptySet();
        if (!isAdmin) {
            assignableRoleIds = authorizationService.getAssignableRoleIds(operator);
            if (Role.isSuperAdminCode(role.getCode()) || !assignableRoleIds.contains(roleId)) {
                throw new BadRequestException("所选角色超出当前允许分配的角色白名单");
            }
        }

        ActionDataScope assignScope = isAdmin
                ? ActionDataScope.all(DataScopePermissions.USER_ASSIGN_ROLE, operator.getId(), operator.getUsername())
                : authorizationService.resolveScope(operator, DataScopePermissions.USER_ASSIGN_ROLE);
        if (assignScope.isDenied()) {
            return PageUtil.noData();
        }

        long offset = (long) (safeCriteria.getPage() - 1) * safeCriteria.getSize();
        boolean excludeSuperAdmin = !isAdmin;
        Long total = userMapper.countUnallocatedUsersByRole(
                roleId, safeCriteria, assignScope, operator.getId(), excludeSuperAdmin);
        if (total == null || total <= 0L) {
            return PageUtil.noData();
        }
        List<User> users = userMapper.findUnallocatedUsersByRole(
                roleId, safeCriteria, assignScope, operator.getId(), excludeSuperAdmin, offset, safeCriteria.getSize());
        if (users == null || users.isEmpty()) {
            return PageUtil.toPage(Collections.emptyList(), total);
        }

        Map<Long, List<RoleSummary>> userRolesMap = isAdmin ? Collections.emptyMap() : loadUserRoleSummaries(users);
        List<RoleUserVo> result = new ArrayList<>(users.size());
        for (User user : users) {
            RoleUserVo vo = toBaseVo(user);
            if (isAdmin) {
                vo.setCanAssign(true);
                vo.setAssignDisabledReason(null);
            } else {
                List<RoleSummary> existing = userRolesMap.getOrDefault(user.getId(), Collections.emptyList());
                if (hasOutOfWhitelistRole(existing, assignableRoleIds)) {
                    vo.setCanAssign(false);
                    vo.setAssignDisabledReason("目标用户持有超出可分配白名单的角色");
                } else {
                    vo.setCanAssign(true);
                    vo.setAssignDisabledReason(null);
                }
            }
            result.add(vo);
        }
        return PageUtil.toPage(result, total);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void assignUsers(Long roleId, Set<Long> userIds) {
        requireRole(roleId);
        Set<Long> cleanUserIds = normalizeUserIds(userIds, "请选择需要分配的用户");
        List<User> targets = requireAllUsers(cleanUserIds);
        User operator = authorizationService.getCurrentOperator();

        Set<Long> toInsertIds = new LinkedHashSet<>();
        List<User> modifiedUsers = new ArrayList<>();
        for (User target : targets) {
            List<Role> existingRoles = roleMapper.findByUserId(target.getId());
            Set<Long> existingRoleIds = extractRoleIds(existingRoles);
            Set<Long> newRoleIds = new LinkedHashSet<>(existingRoleIds);
            newRoleIds.add(roleId);
            authorizationService.checkUserAssignRoles(operator, target, existingRoles, newRoleIds);
            if (!existingRoleIds.contains(roleId)) {
                toInsertIds.add(target.getId());
                modifiedUsers.add(target);
            }
        }

        if (!toInsertIds.isEmpty()) {
            userRoleMapper.insertUsersForRole(roleId, toInsertIds);
            evictCachesAfterCommit(roleId, modifiedUsers);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancelUsers(Long roleId, Set<Long> userIds) {
        Role role = requireRole(roleId);
        Set<Long> cleanUserIds = normalizeUserIds(userIds, "请选择需要取消授权的用户");
        List<User> targets = requireAllUsers(cleanUserIds);
        User operator = authorizationService.getCurrentOperator();
        boolean isSuperAdminRole = Role.isSuperAdminCode(role.getCode());

        Map<Long, List<Role>> existingRolesByUser = new LinkedHashMap<>(targets.size());
        int removingEnabledSuperAdmins = 0;
        for (User target : targets) {
            List<Role> existingRoles = roleMapper.findByUserId(target.getId());
            existingRolesByUser.put(target.getId(), existingRoles);
            Set<Long> existingRoleIds = extractRoleIds(existingRoles);
            if (isSuperAdminRole && Boolean.TRUE.equals(target.getEnabled()) && existingRoleIds.contains(roleId)) {
                removingEnabledSuperAdmins++;
            }
        }
        if (isSuperAdminRole && removingEnabledSuperAdmins > 0) {
            int enabledSuperAdmins = userMapper.countEnabledByRoleCode(ElConstant.SUPER_ADMIN_ROLE);
            if (enabledSuperAdmins - removingEnabledSuperAdmins < 1) {
                throw new BadRequestException("系统至少保留一个启用状态的超级管理员账号");
            }
        }

        Set<Long> toRemoveIds = new LinkedHashSet<>();
        List<User> modifiedUsers = new ArrayList<>();
        for (User target : targets) {
            List<Role> existingRoles = existingRolesByUser.get(target.getId());
            Set<Long> existingRoleIds = extractRoleIds(existingRoles);
            Set<Long> newRoleIds = new LinkedHashSet<>(existingRoleIds);
            newRoleIds.remove(roleId);
            authorizationService.checkUserAssignRoles(operator, target, existingRoles, newRoleIds);
            if (existingRoleIds.contains(roleId)) {
                toRemoveIds.add(target.getId());
                modifiedUsers.add(target);
            }
        }

        if (!toRemoveIds.isEmpty()) {
            userRoleMapper.deleteByRoleIdAndUserIds(roleId, toRemoveIds);
            evictCachesAfterCommit(roleId, modifiedUsers);
        }
    }

    private Role requireRole(Long roleId) {
        if (roleId == null) {
            throw new BadRequestException("角色不存在");
        }
        Role role = roleMapper.findById(roleId);
        if (role == null) {
            throw new BadRequestException("角色不存在");
        }
        return role;
    }

    private Set<Long> normalizeUserIds(Set<Long> userIds, String emptyMessage) {
        if (userIds == null || userIds.isEmpty() || userIds.stream().anyMatch(Objects::isNull)) {
            throw new BadRequestException(emptyMessage);
        }
        return new LinkedHashSet<>(userIds);
    }

    private List<User> requireAllUsers(Set<Long> cleanUserIds) {
        List<User> targets = userMapper.selectBatchIds(cleanUserIds);
        if (targets == null || targets.size() != cleanUserIds.size()) {
            throw new BadRequestException("所选用户中包含不存在的账号");
        }
        return targets;
    }

    private RoleUserQueryCriteria normalizeCriteria(RoleUserQueryCriteria criteria) {
        RoleUserQueryCriteria normalized = new RoleUserQueryCriteria();
        if (criteria != null) {
            if (StringUtils.isNotBlank(criteria.getBlurry())) {
                normalized.setBlurry(criteria.getBlurry().trim());
            }
            normalized.setEnabled(criteria.getEnabled());
            int safePage = criteria.getPage() == null || criteria.getPage() < 1 ? 1 : criteria.getPage();
            int safeSize = criteria.getSize() == null || criteria.getSize() < 1
                    ? 10
                    : Math.min(criteria.getSize(), MAX_PAGE_SIZE);
            normalized.setPage(safePage);
            normalized.setSize(safeSize);
        }
        return normalized;
    }

    private ActionDataScope resolveAllocatedViewScope(User operator, boolean isAdmin) {
        if (isAdmin) {
            return ActionDataScope.all("roles:users", operator.getId(), operator.getUsername());
        }
        ActionDataScope listScope = authorizationService.resolveScope(operator, DataScopePermissions.USER_LIST);
        ActionDataScope assignScope = authorizationService.resolveScope(operator, DataScopePermissions.USER_ASSIGN_ROLE);
        if (listScope.isAll() || assignScope.isAll()) {
            return ActionDataScope.all("roles:users", operator.getId(), operator.getUsername());
        }
        Set<Long> mergedDeptIds = new LinkedHashSet<>();
        if (listScope.getDeptIds() != null) {
            mergedDeptIds.addAll(listScope.getDeptIds());
        }
        if (assignScope.getDeptIds() != null) {
            mergedDeptIds.addAll(assignScope.getDeptIds());
        }
        boolean mergedSelf = listScope.isSelf() || assignScope.isSelf();
        return ActionDataScope.of("roles:users", operator.getId(), operator.getUsername(), mergedDeptIds, mergedSelf);
    }

    private void applyCancelActionFlag(RoleUserVo vo,
                                       User target,
                                       Role currentRole,
                                       User operator,
                                       boolean isAdmin,
                                       boolean hasAssignPerm,
                                       ActionDataScope assignScope,
                                       Set<Long> assignableRoleIds,
                                       boolean isSuperAdminRole,
                                       int enabledSuperAdminCount,
                                       Map<Long, List<RoleSummary>> userRolesMap) {
        if (operator != null && Objects.equals(operator.getId(), target.getId())) {
            vo.setCanCancel(false);
            vo.setCancelDisabledReason("不能修改自己的角色");
            return;
        }
        if (isSuperAdminRole && Boolean.TRUE.equals(target.getEnabled()) && enabledSuperAdminCount <= 1) {
            vo.setCanCancel(false);
            vo.setCancelDisabledReason("系统至少保留一个启用状态的超级管理员账号");
            return;
        }
        if (isAdmin) {
            vo.setCanCancel(true);
            vo.setCancelDisabledReason(null);
            return;
        }
        if (!hasAssignPerm) {
            vo.setCanCancel(false);
            vo.setCancelDisabledReason("当前账号缺少分配角色权限");
            return;
        }
        if (isSuperAdminRole || !assignableRoleIds.contains(currentRole.getId())) {
            vo.setCanCancel(false);
            vo.setCancelDisabledReason("当前角色不在可分配白名单内");
            return;
        }
        List<RoleSummary> targetRoles = userRolesMap.getOrDefault(target.getId(), Collections.emptyList());
        for (RoleSummary item : targetRoles) {
            if (Role.isSuperAdminCode(item.code)) {
                vo.setCanCancel(false);
                vo.setCancelDisabledReason("没有权限修改超级管理员角色");
                return;
            }
        }
        if (!assignScope.allowsDept(target.getDeptId())) {
            vo.setCanCancel(false);
            vo.setCancelDisabledReason("目标用户不在当前账号可分配角色的数据范围内");
            return;
        }
        if (hasOutOfWhitelistRole(targetRoles, assignableRoleIds)) {
            vo.setCanCancel(false);
            vo.setCancelDisabledReason("目标用户持有超出可分配白名单的角色");
            return;
        }
        vo.setCanCancel(true);
        vo.setCancelDisabledReason(null);
    }

    private boolean hasOutOfWhitelistRole(List<RoleSummary> roles, Set<Long> assignableRoleIds) {
        for (RoleSummary item : roles) {
            if (item.id == null || !assignableRoleIds.contains(item.id)) {
                return true;
            }
        }
        return false;
    }

    private Map<Long, List<RoleSummary>> loadUserRoleSummaries(List<User> users) {
        Set<Long> userIds = users.stream()
                .map(User::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (userIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Map<String, Object>> rows = userRoleMapper.findUserRoleRowsByUserIds(userIds);
        if (rows == null || rows.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, List<RoleSummary>> result = new HashMap<>(userIds.size());
        for (Map<String, Object> row : rows) {
            Long userId = toLong(row.get("userId"));
            Long rId = toLong(row.get("roleId"));
            String rCode = row.get("roleCode") == null ? null : row.get("roleCode").toString();
            if (userId != null && rId != null) {
                result.computeIfAbsent(userId, k -> new ArrayList<>()).add(new RoleSummary(rId, rCode));
            }
        }
        return result;
    }

    private Set<Long> extractRoleIds(List<Role> roles) {
        if (roles == null || roles.isEmpty()) {
            return Collections.emptySet();
        }
        return roles.stream()
                .map(Role::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /** 事务提交后再切换缓存版本，避免并发请求按尚未提交的旧角色关系重建当前缓存。 */
    private void evictCachesAfterCommit(Long roleId, List<User> users) {
        UserCacheManager.runAfterCommit(() -> evictAffectedCaches(roleId, users));
    }

    private void evictAffectedCaches(Long roleId, List<User> users) {
        redisUtils.del(CacheKey.ROLE_ID + roleId);
        for (User user : users) {
            Long userId = user.getId();
            userCacheManager.advanceAuthorizationRevision(userId);
            redisUtils.del(CacheKey.USER_ID + userId);
            userCacheManager.cleanUserCache(user.getUsername());
        }
    }

    private RoleUserVo toBaseVo(User user) {
        RoleUserVo vo = new RoleUserVo();
        vo.setId(user.getId());
        vo.setUsername(user.getUsername());
        vo.setNickName(user.getNickName());
        vo.setPhone(user.getPhone());
        vo.setDeptId(user.getDeptId());
        vo.setDeptName(user.getDept() == null ? null : user.getDept().getName());
        vo.setEnabled(user.getEnabled());
        vo.setCreateTime(user.getCreateTime());
        return vo;
    }

    private Long toLong(Object val) {
        if (val instanceof Number) {
            return ((Number) val).longValue();
        }
        if (val != null) {
            try {
                return Long.valueOf(val.toString());
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private static final class RoleSummary {
        private final Long id;
        private final String code;

        private RoleSummary(Long id, String code) {
            this.id = id;
            this.code = code;
        }
    }
}

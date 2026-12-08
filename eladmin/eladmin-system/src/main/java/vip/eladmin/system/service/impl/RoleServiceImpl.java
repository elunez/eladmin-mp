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
package vip.eladmin.system.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.collection.CollectionUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.exception.EntityExistException;
import vip.eladmin.system.auth.service.UserCacheManager;
import vip.eladmin.system.model.resp.AuthorityDto;
import vip.eladmin.system.model.entity.Dept;
import vip.eladmin.system.model.entity.Menu;
import vip.eladmin.system.model.entity.Role;
import vip.eladmin.system.model.entity.User;
import vip.eladmin.system.model.resp.RoleExportVo;
import vip.eladmin.system.model.query.RoleQueryCriteria;
import vip.eladmin.system.mapper.DeptMapper;
import vip.eladmin.system.mapper.RoleDeptMapper;
import vip.eladmin.system.mapper.RoleMapper;
import vip.eladmin.system.mapper.RoleMenuMapper;
import vip.eladmin.system.mapper.UserMapper;
import vip.eladmin.system.service.RoleService;
import vip.eladmin.common.constant.CacheKey;
import vip.eladmin.common.utils.ExcelUtil;
import vip.eladmin.common.model.PageResult;
import vip.eladmin.common.utils.PageUtil;
import vip.eladmin.common.utils.RedisUtils;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.common.enums.DataScopeEnum;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 角色业务服务实现
 *
 * @author Zheng Jie
 * @date 2018-12-03
 */
@Service
@RequiredArgsConstructor
public class RoleServiceImpl extends ServiceImpl<RoleMapper, Role> implements RoleService {

    private final RoleMapper roleMapper;
    private final RoleDeptMapper roleDeptMapper;
    private final RoleMenuMapper roleMenuMapper;
    private final DeptMapper deptMapper;
    private final RedisUtils redisUtils;
    private final UserMapper userMapper;
    private final UserCacheManager userCacheManager;

    /**
     * 查询系统内全部角色（不含明细回填）
     *
     * @return 全部角色列表
     */
    @Override
    public List<Role> queryAll() {
        return roleMapper.queryAll();
    }

    /**
     * 按条件查询角色列表并回填菜单、自定义部门及可分配角色详情
     *
     * @param criteria 查询条件
     * @return 角色列表
     */
    @Override
    public List<Role> queryAll(RoleQueryCriteria criteria) {
        List<Role> roles = roleMapper.findAll(criteria);
        enrichRoleDetails(roles);
        return roles;
    }

    /**
     * 按条件分页查询角色并回填角色明细
     *
     * @param criteria 查询条件
     * @param page     分页参数
     * @return 分页结果
     */
    @Override
    public PageResult<Role> queryAll(RoleQueryCriteria criteria, Page<Object> page) {
        criteria.setOffset(page.offset());
        List<Role> roles = roleMapper.findAll(criteria);
        enrichRoleDetails(roles);
        Long total = roleMapper.countAll(criteria);
        return PageUtil.toPage(roles, total);
    }

    /**
     * 按角色 ID 查询详情（优先走 Redis 缓存）
     *
     * @param id 角色 ID
     * @return 角色详情
     */
    @Override
    public Role findById(long id) {
        String key = CacheKey.ROLE_ID + id;
        Role role = redisUtils.get(key, Role.class);
        if (role == null) {
            role = roleMapper.findById(id);
            if (role != null) {
                enrichRoleDetails(Collections.singletonList(role));
                redisUtils.set(key, role, 1, TimeUnit.DAYS);
            }
        }
        return role;
    }

    /**
     * 一站式新增角色，校验名称唯一性、数据范围、自定义部门、可分配角色白名单并落库关联表
     *
     * @param resources 待创建的角色信息
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void create(Role resources) {
        if (roleMapper.findByName(resources.getName()) != null) {
            throw new EntityExistException(Role.class, "name", resources.getName());
        }
        DataScopeEnum scopeEnum = DataScopeEnum.require(resources.getDataScope());
        Set<Long> customDeptIds = validateCustomDeptIds(scopeEnum, resources.getDeptIds());
        Set<Long> assignableRoleIds = validateAssignableRoleIds(resources.getAssignableRoleIds());
        Set<Menu> menus = resolveMenus(resources);

        resources.setDataScope(scopeEnum.getCode());
        resources.setAssignableRoleIdsRaw(Role.joinIdList(assignableRoleIds));
        save(resources);

        if (scopeEnum == DataScopeEnum.CUSTOM && !customDeptIds.isEmpty()) {
            roleDeptMapper.insertData(resources.getId(), customDeptIds);
        }
        if (menus != null && !menus.isEmpty()) {
            roleMenuMapper.insertData(resources.getId(), menus);
        }
    }

    /**
     * 一站式更新角色基础信息、数据范围、自定义部门、可分配角色白名单及菜单权限，并清理相关缓存
     *
     * @param resources 待更新的角色信息
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Role resources) {
        Role role = getById(resources.getId());
        if (role == null) {
            throw new BadRequestException("角色不存在");
        }
        Role role1 = roleMapper.findByName(resources.getName());
        if (role1 != null && !role1.getId().equals(role.getId())) {
            throw new EntityExistException(Role.class, "name", resources.getName());
        }
        DataScopeEnum scopeEnum = DataScopeEnum.require(resources.getDataScope());
        Set<Long> customDeptIds = validateCustomDeptIds(scopeEnum, resources.getDeptIds());
        Set<Long> assignableRoleIds = validateAssignableRoleIds(resources.getAssignableRoleIds());
        Set<Menu> menus = resolveMenus(resources);

        role.setName(resources.getName());
        role.setDataScope(scopeEnum.getCode());
        role.setDescription(resources.getDescription());
        if (resources.getAssignableRoleIds() != null) {
            role.setAssignableRoleIdsRaw(Role.joinIdList(assignableRoleIds));
        }
        saveOrUpdate(role);

        roleDeptMapper.deleteByRoleId(role.getId());
        if (scopeEnum == DataScopeEnum.CUSTOM && !customDeptIds.isEmpty()) {
            roleDeptMapper.insertData(role.getId(), customDeptIds);
        }

        if (menus != null) {
            roleMenuMapper.deleteByRoleId(role.getId());
            if (!menus.isEmpty()) {
                roleMenuMapper.insertData(role.getId(), menus);
            }
        }

        delCaches(role.getId(), null);
    }

    /**
     * 批量删除角色及其部门、菜单关联关系，并清理其他角色可分配白名单中的残留引用
     *
     * @param ids 待删除的角色 ID 集合
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Set<Long> ids) {
        for (Long id : ids) {
            delCaches(id, null);
        }
        removeBatchByIds(ids);
        roleDeptMapper.deleteByRoleIds(ids);
        roleMenuMapper.deleteByRoleIds(ids);
        // 清理其他角色 assignable_role_ids 中指向被删角色的残留 ID
        cleanDeletedRoleReferences(ids);
    }

    /**
     * 扫描剩余角色的可分配白名单，移除指向已删除角色的残留 ID 并刷新缓存
     *
     * @param deletedIds 本次已删除的角色 ID 集合
     */
    private void cleanDeletedRoleReferences(Set<Long> deletedIds) {
        List<Role> remainingRoles = list();
        if (CollUtil.isEmpty(remainingRoles)) {
            return;
        }
        for (Role other : remainingRoles) {
            if (other == null || StringUtils.isBlank(other.getAssignableRoleIdsRaw())) {
                continue;
            }
            Set<Long> existing = Role.parseIdList(other.getAssignableRoleIdsRaw());
            if (existing.removeAll(deletedIds)) {
                other.setAssignableRoleIdsRaw(Role.joinIdList(existing));
                updateById(other);
                delCaches(other.getId(), null);
            }
        }
    }

    /**
     * 按用户 ID 查询其持有的角色列表（带 Redis 缓存）
     *
     * @param userId 用户 ID
     * @return 用户角色列表
     */
    @Override
    public List<Role> findByUsersId(Long userId) {
        String key = CacheKey.ROLE_USER + userId;
        List<Role> roles = redisUtils.getList(key, Role.class);
        if (CollUtil.isEmpty(roles)) {
            roles = roleMapper.findByUserId(userId);
            redisUtils.set(key, roles, 1, TimeUnit.DAYS);
        }
        return roles;
    }

    /**
     * 汇总用户全部角色对应的菜单权限标识，用于 Spring Security 鉴权（超管返回 {@code admin}）
     *
     * @param user 目标用户
     * @return 权限标识列表
     */
    @Override
    public List<AuthorityDto> buildPermissions(User user) {
        String key = CacheKey.ROLE_AUTH + user.getId();
        List<AuthorityDto> authorityDtos = redisUtils.getList(key, AuthorityDto.class);
        if (CollUtil.isEmpty(authorityDtos)) {
            Set<String> permissions = new HashSet<>();
            if (Boolean.TRUE.equals(user.getIsAdmin())) {
                permissions.add("admin");
                return permissions.stream().map(AuthorityDto::new)
                        .collect(Collectors.toList());
            }
            List<Role> roles = roleMapper.findByUserId(user.getId());
            permissions = roles.stream()
                    .filter(role -> role.getMenus() != null)
                    .flatMap(role -> role.getMenus().stream())
                    .map(Menu::getPermission)
                    .filter(StringUtils::isNotBlank)
                    .collect(Collectors.toSet());
            authorityDtos = permissions.stream().map(AuthorityDto::new)
                    .collect(Collectors.toList());
            redisUtils.set(key, authorityDtos, 1, TimeUnit.HOURS);
        }
        return authorityDtos;
    }

    /**
     * 将角色列表导出为 Excel
     *
     * @param roles    待导出的角色列表
     * @param response HTTP 响应对象
     * @throws IOException 写入响应流失败时抛出
     */
    @Override
    public void download(List<Role> roles, HttpServletResponse response) throws IOException {
        List<RoleExportVo> list = new ArrayList<>();
        for (Role role : roles) {
            DataScopeEnum scopeEnum = DataScopeEnum.find(role.getDataScope());
            RoleExportVo vo = new RoleExportVo();
            vo.setName(role.getName());
            vo.setDataScope(scopeEnum == null ? role.getDataScope() : scopeEnum.getLabel());
            vo.setAssignableRoles(role.getAssignableRoleNames() == null ? "" : String.join("、", role.getAssignableRoleNames()));
            vo.setDescription(role.getDescription());
            vo.setCreateTime(role.getCreateTime());
            list.add(vo);
        }
        ExcelUtil.exportExcel(list, RoleExportVo.class, response);
    }

    /**
     * 删除角色前校验所选角色是否仍被用户绑定
     *
     * @param ids 待删除的角色 ID 集合
     */
    @Override
    public void verification(Set<Long> ids) {
        if (userMapper.countByRoles(ids) > 0) {
            throw new BadRequestException("所选角色存在用户关联，请解除关联再试！");
        }
    }

    /**
     * 查询绑定了指定菜单的全部角色
     *
     * @param menuId 菜单 ID
     * @return 角色列表
     */
    @Override
    public List<Role> findByMenuId(Long menuId) {
        return roleMapper.findByMenuId(menuId);
    }

    /**
     * 批量回填角色的 menuIds、deptIds、assignableRoleIds 及 assignableRoleNames。
     * 每条角色分配独立的集合实例，避免 Fastjson2 ReferenceDetection 产生 $ref。
     */
    private void enrichRoleDetails(List<Role> roles) {
        if (CollUtil.isEmpty(roles)) {
            return;
        }
        Set<Long> roleIds = roles.stream()
                .map(Role::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (roleIds.isEmpty()) {
            return;
        }

        Map<Long, Set<Long>> deptMap = new HashMap<>();
        List<Map<String, Object>> deptPairs = roleDeptMapper.findRoleDeptPairsByRoleIds(roleIds);
        if (deptPairs != null) {
            for (Map<String, Object> pair : deptPairs) {
                Long roleId = toLong(pair.get("roleId"));
                Long deptId = toLong(pair.get("deptId"));
                if (roleId != null && deptId != null) {
                    deptMap.computeIfAbsent(roleId, k -> new LinkedHashSet<>()).add(deptId);
                }
            }
        }

        Map<Long, String> roleNameMap = new HashMap<>();
        List<Role> allRoles = roleMapper.queryAll();
        if (allRoles != null) {
            for (Role item : allRoles) {
                if (item != null && item.getId() != null) {
                    roleNameMap.put(item.getId(), item.getName());
                }
            }
        }

        for (Role role : roles) {
            Set<Long> menuIds = new LinkedHashSet<>();
            if (role.getMenus() != null) {
                role.getMenus().stream()
                        .filter(Objects::nonNull)
                        .map(Menu::getId)
                        .filter(Objects::nonNull)
                        .forEach(menuIds::add);
            }
            role.setMenuIds(menuIds);
            role.setDeptIds(new LinkedHashSet<>(deptMap.getOrDefault(role.getId(), Collections.emptySet())));

            Set<Long> targetRoleIds = Role.parseIdList(role.getAssignableRoleIdsRaw());
            role.setAssignableRoleIds(targetRoleIds);
            List<String> targetRoleNames = new ArrayList<>();
            for (Long targetId : targetRoleIds) {
                String name = roleNameMap.get(targetId);
                if (StringUtils.isNotBlank(name)) {
                    targetRoleNames.add(name);
                }
            }
            role.setAssignableRoleNames(targetRoleNames);
        }
    }

    /**
     * 校验自定义数据范围下的部门 ID 集合：仅 {@link DataScopeEnum#CUSTOM} 时必填且均须存在
     *
     * @param scopeEnum 角色数据范围枚举
     * @param deptIds   提交的自定义部门 ID 集合
     * @return 去重校验后的部门 ID 集合；非 CUSTOM 时返回空集合
     */
    private Set<Long> validateCustomDeptIds(DataScopeEnum scopeEnum, Set<Long> deptIds) {
        if (scopeEnum != DataScopeEnum.CUSTOM) {
            return Collections.emptySet();
        }
        if (deptIds == null || deptIds.isEmpty() || deptIds.stream().anyMatch(Objects::isNull)) {
            throw new BadRequestException("自定义数据权限必须至少选择一个有效部门");
        }
        Set<Long> cleanDeptIds = new LinkedHashSet<>(deptIds);
        List<Dept> existingDepts = deptMapper.selectBatchIds(cleanDeptIds);
        if (existingDepts == null || existingDepts.size() != cleanDeptIds.size()) {
            throw new BadRequestException("自定义数据权限包含不存在的部门");
        }
        return cleanDeptIds;
    }

    /**
     * 校验可分配角色白名单 ID 集合无空值且均存在于数据库
     *
     * @param assignableRoleIds 提交的可分配角色 ID 集合
     * @return 去重校验后的角色 ID 集合
     */
    private Set<Long> validateAssignableRoleIds(Set<Long> assignableRoleIds) {
        if (assignableRoleIds == null || assignableRoleIds.isEmpty()) {
            return Collections.emptySet();
        }
        if (assignableRoleIds.stream().anyMatch(Objects::isNull)) {
            throw new BadRequestException("可分配角色白名单包含无效的角色ID");
        }
        Set<Long> cleanIds = new LinkedHashSet<>(assignableRoleIds);
        List<Role> existingRoles = roleMapper.selectBatchIds(cleanIds);
        if (existingRoles == null || existingRoles.size() != cleanIds.size()) {
            throw new BadRequestException("可分配角色白名单包含不存在的角色");
        }
        return cleanIds;
    }

    /**
     * 解析角色提交的菜单集合：优先使用 {@code menuIds} 构造菜单实体，未传时回退读取 {@code menus}
     *
     * @param resources 角色请求体
     * @return 菜单实体集合；若两字段均未传则返回 {@code null}（更新时表示不修改菜单）
     */
    private Set<Menu> resolveMenus(Role resources) {
        if (resources.getMenuIds() != null) {
            if (resources.getMenuIds().stream().anyMatch(Objects::isNull)) {
                throw new BadRequestException("菜单权限包含无效的菜单ID");
            }
            Set<Menu> result = new LinkedHashSet<>();
            for (Long menuId : resources.getMenuIds()) {
                Menu menu = new Menu();
                menu.setId(menuId);
                result.add(menu);
            }
            return result;
        }
        return resources.getMenus();
    }

    /**
     * 将数据库查询返回的主键值安全转换为 {@link Long}
     *
     * @param val 原始列值
     * @return 转换后的长整型值，{@code null} 时返回 {@code null}
     */
    private Long toLong(Object val) {
        if (val == null) {
            return null;
        }
        if (val instanceof Number) {
            return ((Number) val).longValue();
        }
        return Long.valueOf(val.toString());
    }

    /**
     * 清理指定角色及受其影响用户的权限、菜单和角色缓存
     *
     * @param id    角色 ID
     * @param users 已知关联用户列表；为空时自动按角色 ID 查询
     */
    public void delCaches(Long id, List<User> users) {
        users = CollectionUtil.isEmpty(users) ? userMapper.findByRoleId(id) : users;
        if (CollectionUtil.isNotEmpty(users)) {
            users.forEach(item -> userCacheManager.cleanUserCache(item.getUsername()));
            Set<Long> userIds = users.stream().map(User::getId).collect(Collectors.toSet());
            redisUtils.delByKeys(CacheKey.MENU_USER, userIds);
            redisUtils.delByKeys(CacheKey.ROLE_AUTH, userIds);
            redisUtils.delByKeys(CacheKey.ROLE_USER, userIds);
        }
        redisUtils.del(CacheKey.ROLE_ID + id);
    }
}

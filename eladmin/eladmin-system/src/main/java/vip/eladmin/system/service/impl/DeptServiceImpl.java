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
import cn.hutool.core.util.ObjectUtil;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.system.model.entity.Dept;
import vip.eladmin.system.model.entity.User;
import vip.eladmin.system.model.resp.DeptExportVo;
import vip.eladmin.system.model.query.DeptQueryCriteria;
import vip.eladmin.system.mapper.DeptMapper;
import vip.eladmin.system.mapper.RoleDeptMapper;
import vip.eladmin.system.mapper.UserMapper;
import vip.eladmin.system.service.AuthorizationService;
import vip.eladmin.system.service.DataScopePermissions;
import vip.eladmin.system.service.DeptService;
import vip.eladmin.common.constant.CacheKey;
import vip.eladmin.common.utils.ExcelUtil;
import vip.eladmin.common.utils.RedisUtils;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.common.model.ActionDataScope;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 部门业务服务实现
 *
 * @author Zheng Jie
 * @date 2019-03-25
 */
@Service
@RequiredArgsConstructor
public class DeptServiceImpl extends ServiceImpl<DeptMapper, Dept> implements DeptService {

    private static final Set<String> ALLOWED_DEPT_QUERY_PERMISSIONS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            DataScopePermissions.DEPT_LIST,
            DataScopePermissions.DEPT_ADD,
            DataScopePermissions.DEPT_EDIT,
            DataScopePermissions.USER_LIST,
            DataScopePermissions.USER_ADD,
            DataScopePermissions.USER_EDIT
    )));

    private final DeptMapper deptMapper;
    private final UserMapper userMapper;
    private final RedisUtils redisUtils;
    private final RoleDeptMapper roleDeptMapper;
    private final AuthorizationService authorizationService;

    /**
     * 按当前操作人在指定权限场景下的数据范围查询部门列表（支持懒加载首层裁剪及仅本人场景兜底）
     *
     * @param criteria 查询条件（可携带 {@code permission} 指定校验场景）
     * @param isQuery  是否为页面树形列表查询（{@code true} 时在无筛选条件下仅返回当前可见顶层节点）
     * @return 可见部门列表
     * @throws Exception 反射检查查询条件字段时可能抛出
     */
    @Override
    public List<Dept> queryAll(DeptQueryCriteria criteria, Boolean isQuery) throws Exception {
        User operator = authorizationService.getCurrentOperator();
        String permission = resolveDeptQueryPermission(operator, criteria);
        ActionDataScope scope = authorizationService.resolveScope(operator, permission);

        boolean hasSearchFilter = hasSearchFilter(criteria);
        if (scope.isAll()) {
            if (Boolean.TRUE.equals(isQuery) && !hasSearchFilter) {
                criteria.setPidIsNull(true);
            }
            criteria.setIds(null);
            return deptMapper.findAll(criteria);
        }

        Set<Long> allowedDeptIds = new LinkedHashSet<>(scope.getDeptIds());
        // 仅本人查看用户场景下，允许左侧部门树展示本人所属部门节点（用户数据仍严格按 user_id 过滤）
        if (allowedDeptIds.isEmpty() && scope.isSelf() && operator.getDeptId() != null
                && DataScopePermissions.USER_LIST.equals(permission)) {
            allowedDeptIds.add(operator.getDeptId());
        }
        if (allowedDeptIds.isEmpty()) {
            return Collections.emptyList();
        }

        criteria.setPidIsNull(null);
        criteria.setIds(new ArrayList<>(allowedDeptIds));
        List<Dept> list = deptMapper.findAll(criteria);
        if (Boolean.TRUE.equals(isQuery) && !hasSearchFilter) {
            return deduplicationAndAdjustSubCount(list);
        }
        return list;
    }

    /**
     * 按当前操作人数据范围查询部门全量树（无筛选条件时按可见节点重算 {@code subCount}，筛选时保留命中的匹配节点）
     *
     * @param criteria 查询条件
     * @return 部门树根节点列表
     * @throws Exception 反射检查查询条件字段时可能抛出
     */
    @Override
    public List<Dept> queryTree(DeptQueryCriteria criteria) throws Exception {
        DeptQueryCriteria effectiveCriteria = criteria == null ? new DeptQueryCriteria() : criteria;
        effectiveCriteria.setPidIsNull(null);
        List<Dept> list = queryAll(effectiveCriteria, false);
        if (CollUtil.isEmpty(list)) {
            return Collections.emptyList();
        }
        return assembleDeptTree(list, !hasTreeFilter(effectiveCriteria));
    }

    /**
     * 判断部门全量树查询是否携带业务过滤条件（用于决定是否按可见子节点重算 {@code subCount}）
     *
     * @param criteria 查询条件
     * @return 存在有效业务筛选条件返回 true
     */
    private boolean hasTreeFilter(DeptQueryCriteria criteria) {
        return criteria != null && (StringUtils.isNotBlank(criteria.getName())
                || criteria.getEnabled() != null
                || criteria.getPid() != null
                || CollUtil.isNotEmpty(criteria.getCreateTime()));
    }

    /**
     * 将扁平部门列表组装为父子嵌套树，父节点不可见或被筛选排除的节点自动作为根节点返回
     *
     * @param deptList            已按数据范围与条件过滤的部门列表
     * @param recalculateSubCount 是否将 {@code subCount} 重算为当前可见直接子节点数
     * @return 树根节点列表
     */
    private List<Dept> assembleDeptTree(List<Dept> deptList, boolean recalculateSubCount) {
        Map<Long, Dept> byId = new LinkedHashMap<>(deptList.size());
        for (Dept dept : deptList) {
            if (dept == null || dept.getId() == null) {
                continue;
            }
            dept.setChildren(null);
            if (recalculateSubCount) {
                dept.setSubCount(0);
            }
            byId.put(dept.getId(), dept);
        }
        List<Dept> roots = new ArrayList<>();
        for (Dept dept : byId.values()) {
            Dept parent = dept.getPid() == null ? null : byId.get(dept.getPid());
            if (parent != null && !Objects.equals(parent.getId(), dept.getId())) {
                if (parent.getChildren() == null) {
                    parent.setChildren(new ArrayList<>());
                }
                parent.getChildren().add(dept);
                if (recalculateSubCount) {
                    parent.setSubCount(parent.getChildren().size());
                }
            } else {
                roots.add(dept);
            }
        }
        return roots;
    }

    /**
     * 解析本次部门查询应依据的权限码：显式传入时校验白名单，未传时优先 {@code dept:list} 并回退至 {@code user:list}
     *
     * @param operator 当前操作人
     * @param criteria 查询条件
     * @return 生效的操作权限码
     */
    private String resolveDeptQueryPermission(User operator, DeptQueryCriteria criteria) {
        if (criteria != null && StringUtils.isNotBlank(criteria.getPermission())) {
            String permission = criteria.getPermission().trim();
            if (!ALLOWED_DEPT_QUERY_PERMISSIONS.contains(permission)) {
                throw new BadRequestException("不支持的部门查询权限场景：" + permission);
            }
            return permission;
        }
        if (authorizationService.hasPermission(operator, DataScopePermissions.DEPT_LIST)) {
            return DataScopePermissions.DEPT_LIST;
        }
        return DataScopePermissions.USER_LIST;
    }

    /**
     * 判断部门查询条件中是否包含除默认控制字段外的有效业务过滤项（如名称、时间范围、pid 等）
     *
     * @param criteria 查询条件对象
     * @return 存在有效业务筛选条件返回 true
     * @throws IllegalAccessException 反射读取字段值失败时抛出
     */
    private boolean hasSearchFilter(DeptQueryCriteria criteria) throws IllegalAccessException {
        if (criteria == null) {
            return false;
        }
        List<Field> fields = StringUtils.getAllFields(criteria.getClass(), new ArrayList<>());
        Set<String> ignoredFields = new HashSet<>(Arrays.asList("pidIsNull", "enabled", "ids", "permission"));
        for (Field field : fields) {
            if (ignoredFields.contains(field.getName())) {
                continue;
            }
            field.setAccessible(true);
            Object val = field.get(criteria);
            if (val instanceof String) {
                if (StringUtils.isNotBlank((String) val)) {
                    return true;
                }
            } else if (val instanceof Collection) {
                if (!((Collection<?>) val).isEmpty()) {
                    return true;
                }
            } else if (ObjectUtil.isNotNull(val)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 按部门 ID 查询详情（优先走 Redis 缓存）
     *
     * @param id 部门 ID
     * @return 部门信息
     */
    @Override
    public Dept findById(Long id) {
        String key = CacheKey.DEPT_ID + id;
        Dept dept = redisUtils.get(key, Dept.class);
        if (dept == null) {
            dept = deptMapper.selectById(id);
            if (dept != null) {
                redisUtils.set(key, dept, 1, TimeUnit.DAYS);
            }
        }
        return dept;
    }

    /**
     * 查询指定上级部门的直接子部门列表
     *
     * @param pid 上级部门 ID
     * @return 直接子部门列表
     */
    @Override
    public List<Dept> findByPid(long pid) {
        return deptMapper.findByPid(pid);
    }

    /**
     * 新增部门并校验操作人 {@code dept:add} 数据范围，同步维护上级部门子节点计数与缓存
     *
     * @param resources 待新增的部门信息
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void create(Dept resources) {
        if (resources == null) {
            throw new BadRequestException("部门信息不能为空");
        }
        User operator = authorizationService.getCurrentOperator();
        ActionDataScope scope = authorizationService.resolveScope(operator, DataScopePermissions.DEPT_ADD);
        Long pid = resources.getPid();
        if (!scope.isAll()) {
            if (scope.getDeptIds().isEmpty()) {
                throw new BadRequestException("无权在当前数据范围内新增部门");
            }
            if (pid == null) {
                throw new BadRequestException("仅全部数据范围管理员可创建顶级部门");
            }
            if (!scope.getDeptIds().contains(pid)) {
                throw new BadRequestException("无权在该上级部门下新增子部门");
            }
        }
        if (pid != null && deptMapper.selectById(pid) == null) {
            throw new BadRequestException("上级部门不存在");
        }
        resources.setSubCount(0);
        deptMapper.insert(resources);
        updateSubCnt(pid);
        delCaches(pid);
    }

    /**
     * 更新部门信息，校验 {@code dept:edit} 数据范围与跨子树移动边界，防成环并同步刷新子节点计数与缓存
     *
     * @param resources 待更新的部门信息
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Dept resources) {
        if (resources == null || resources.getId() == null) {
            throw new BadRequestException("部门ID不能为空");
        }
        User operator = authorizationService.getCurrentOperator();
        ActionDataScope scope = authorizationService.resolveScope(operator, DataScopePermissions.DEPT_EDIT);
        if (!scope.isAll() && !scope.getDeptIds().contains(resources.getId())) {
            throw new BadRequestException("无权修改数据范围外的部门");
        }
        Dept existing = deptMapper.selectById(resources.getId());
        if (existing == null) {
            throw new BadRequestException("部门不存在");
        }
        Long oldPid = existing.getPid();
        Long newPid = resources.getPid();
        if (newPid != null && existing.getId().equals(newPid)) {
            throw new BadRequestException("上级不能为自己");
        }
        if (!Objects.equals(oldPid, newPid)) {
            if (!scope.isAll()) {
                if (newPid == null) {
                    throw new BadRequestException("仅全部数据范围管理员可将部门设为顶级部门");
                }
                if (oldPid == null || !scope.getDeptIds().contains(oldPid)) {
                    throw new BadRequestException("无权变更当前数据范围边界部门的上级部门");
                }
                if (!scope.getDeptIds().contains(newPid)) {
                    throw new BadRequestException("无权将部门移动到数据范围外的上级部门");
                }
                Set<Long> subtreeIds = authorizationService.expandDeptAndChildren(existing.getId());
                if (!scope.getDeptIds().containsAll(subtreeIds)) {
                    throw new BadRequestException("无权移动包含数据范围外子部门的部门");
                }
            }
            if (newPid != null) {
                Dept newParent = deptMapper.selectById(newPid);
                if (newParent == null) {
                    throw new BadRequestException("上级部门不存在");
                }
                // 多级成环校验：防止将上级设置为自身任意后代节点导致递归栈溢出
                Long parentId = newParent.getPid();
                Set<Long> visited = new HashSet<>();
                visited.add(newPid);
                while (parentId != null) {
                    if (parentId.equals(existing.getId()) || !visited.add(parentId)) {
                        throw new BadRequestException("部门上级不能形成循环");
                    }
                    Dept parent = deptMapper.selectById(parentId);
                    if (parent == null) {
                        break;
                    }
                    parentId = parent.getPid();
                }
            }
        }
        existing.setName(resources.getName());
        existing.setDeptSort(resources.getDeptSort());
        existing.setEnabled(resources.getEnabled());
        existing.setPid(newPid);
        deptMapper.updateById(existing);
        updateSubCnt(oldPid);
        updateSubCnt(newPid);
        delCaches(existing.getId());
        if (oldPid != null) {
            delCaches(oldPid);
        }
        if (newPid != null && !newPid.equals(oldPid)) {
            delCaches(newPid);
        }
    }

    /**
     * 批量删除部门集合，校验 {@code dept:del} 数据范围，同步清理缓存并更新父节点子节点计数
     *
     * @param depts 待删除的部门集合
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Set<Dept> depts) {
        if (CollUtil.isEmpty(depts)) {
            return;
        }
        Set<Long> deptIds = depts.stream()
                .filter(Objects::nonNull)
                .map(Dept::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        checkDeleteScope(deptIds);
        for (Dept dept : depts) {
            if (dept == null || dept.getId() == null) {
                continue;
            }
            delCaches(dept.getId());
            deptMapper.deleteById(dept.getId());
            updateSubCnt(dept.getPid());
        }
    }

    /**
     * 按部门 ID 集合先校验 {@code dept:del} 数据范围，再展开全部子孙部门校验范围与关联关系后删除
     *
     * @param ids 待删除的部门 ID 集合
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteByIds(Set<Long> ids) {
        if (CollUtil.isEmpty(ids)) {
            throw new BadRequestException("请选择需要删除的部门");
        }
        Set<Long> targetIds = ids.stream()
                .filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        if (targetIds.isEmpty()) {
            throw new BadRequestException("请选择需要删除的部门");
        }
        User operator = authorizationService.getCurrentOperator();
        ActionDataScope scope = authorizationService.resolveScope(operator, DataScopePermissions.DEPT_DEL);
        if (!scope.isAll() && !scope.getDeptIds().containsAll(targetIds)) {
            throw new BadRequestException("无权删除数据范围外的部门");
        }
        Set<Dept> depts = new LinkedHashSet<>();
        Set<Long> visited = new HashSet<>();
        for (Long id : targetIds) {
            Dept current = deptMapper.selectById(id);
            if (current == null || !visited.add(current.getId())) {
                continue;
            }
            depts.add(current);
            collectSubDepts(current.getId(), depts, visited);
        }
        if (depts.isEmpty()) {
            return;
        }
        if (!scope.isAll()) {
            for (Dept dept : depts) {
                if (!scope.getDeptIds().contains(dept.getId())) {
                    throw new BadRequestException("无权删除包含数据范围外子部门的部门");
                }
            }
        }
        verification(depts);
        delete(depts);
    }

    private void checkDeleteScope(Collection<Long> deptIds) {
        if (CollUtil.isEmpty(deptIds)) {
            return;
        }
        User operator = authorizationService.getCurrentOperator();
        ActionDataScope scope = authorizationService.resolveScope(operator, DataScopePermissions.DEPT_DEL);
        if (!scope.isAll() && !scope.getDeptIds().containsAll(deptIds)) {
            throw new BadRequestException("无权删除数据范围外的部门");
        }
    }

    private void collectSubDepts(Long pid, Set<Dept> depts, Set<Long> visited) {
        List<Dept> children = deptMapper.findByPid(pid);
        if (CollUtil.isEmpty(children)) {
            return;
        }
        for (Dept child : children) {
            if (child == null || child.getId() == null || !visited.add(child.getId())) {
                continue;
            }
            depts.add(child);
            collectSubDepts(child.getId(), depts, visited);
        }
    }

    /**
     * 将部门列表导出为 Excel
     *
     * @param depts    待导出的部门列表
     * @param response HTTP 响应对象
     * @throws IOException 写入响应流失败时抛出
     */
    @Override
    public void download(List<Dept> depts, HttpServletResponse response) throws IOException {
        List<DeptExportVo> list = new ArrayList<>();
        for (Dept dept : depts) {
            DeptExportVo vo = new DeptExportVo();
            vo.setName(dept.getName());
            vo.setEnabled(Boolean.TRUE.equals(dept.getEnabled()) ? "启用" : "停用");
            vo.setCreateTime(dept.getCreateTime());
            list.add(vo);
        }
        ExcelUtil.exportExcel(list, DeptExportVo.class, response);
    }

    /**
     * 递归收集指定部门列表及其全部下级子部门，用于级联删除与关联校验
     *
     * @param menuList 当前层级的部门列表
     * @param deptSet  结果累积集合
     * @return 包含全部后代部门的集合
     */
    @Override
    public Set<Dept> getDeleteDepts(List<Dept> menuList, Set<Dept> deptSet) {
        for (Dept dept : menuList) {
            deptSet.add(dept);
            List<Dept> depts = deptMapper.findByPid(dept.getId());
            if (CollUtil.isNotEmpty(depts)) {
                getDeleteDepts(depts, deptSet);
            }
        }
        return deptSet;
    }

    /**
     * 递归向上收集指定部门的同级部门与各级祖先部门，用于编辑弹窗回显完整层级路径
     *
     * @param dept  当前部门节点
     * @param depts 结果累积列表
     * @return 包含同级及所有祖先节点的部门列表
     */
    @Override
    public List<Dept> getSuperior(Dept dept, List<Dept> depts) {
        return getSuperior(dept, depts, new HashSet<>());
    }

    private List<Dept> getSuperior(Dept dept, List<Dept> depts, Set<Long> visited) {
        if (dept == null || (dept.getId() != null && !visited.add(dept.getId()))) {
            return depts;
        }
        if (dept.getPid() == null) {
            depts.addAll(deptMapper.findByPidIsNull());
            return depts;
        }
        depts.addAll(deptMapper.findByPid(dept.getPid()));
        if (visited.contains(dept.getPid())) {
            return depts;
        }
        return getSuperior(findById(dept.getPid()), depts, visited);
    }

    /**
     * 按当前操作人在指定权限场景下的数据范围构建同级与上级部门树；
     * 非全量范围时严格限定在可见部门集合内建树，避免泄露越权的上级或兄弟部门
     *
     * @param ids        当前选中或正在编辑的部门 ID 列表
     * @param exclude    是否排除 {@code ids} 自身及其下级部门（编辑部门选上级时防止成环）
     * @param permission 权限场景码（如 {@code user:edit}、{@code dept:list}）
     * @return 包含 {@code totalElements} 与 {@code content} 的树形结构 Map
     */
    @Override
    public Object getSuperiorTree(List<Long> ids, Boolean exclude, String permission) {
        User operator = authorizationService.getCurrentOperator();
        DeptQueryCriteria permissionCarrier = new DeptQueryCriteria();
        permissionCarrier.setPermission(permission);
        String effectivePermission = resolveDeptQueryPermission(operator, permissionCarrier);
        ActionDataScope scope = authorizationService.resolveScope(operator, effectivePermission);

        if (scope.isAll()) {
            Set<Dept> deptSet = new LinkedHashSet<>();
            if (CollUtil.isNotEmpty(ids)) {
                for (Long id : ids) {
                    Dept dept = findById(id);
                    if (dept == null) {
                        continue;
                    }
                    List<Dept> depts = getSuperior(dept, new ArrayList<>());
                    if (Boolean.TRUE.equals(exclude)) {
                        for (Dept data : depts) {
                            if (data.getId().equals(dept.getPid())) {
                                data.setSubCount(Math.max(0, data.getSubCount() - 1));
                            }
                        }
                        // 编辑部门时不显示自己以及自己下级的数据，避免出现PID数据环形问题
                        depts = depts.stream().filter(i -> !ids.contains(i.getId())).collect(Collectors.toList());
                    }
                    deptSet.addAll(depts);
                }
            }
            return buildTree(new ArrayList<>(deptSet));
        }

        Set<Long> allowedDeptIds = new LinkedHashSet<>(scope.getDeptIds());
        if (allowedDeptIds.isEmpty() && scope.isSelf() && operator.getDeptId() != null
                && (DataScopePermissions.USER_LIST.equals(effectivePermission)
                || DataScopePermissions.USER_EDIT.equals(effectivePermission))) {
            allowedDeptIds.add(operator.getDeptId());
        }
        if (Boolean.TRUE.equals(exclude) && CollUtil.isNotEmpty(ids)) {
            for (Long id : ids) {
                Dept dept = findById(id);
                if (dept != null) {
                    Set<Dept> toExclude = getDeleteDepts(Collections.singletonList(dept), new HashSet<>());
                    toExclude.stream().map(Dept::getId).forEach(allowedDeptIds::remove);
                } else {
                    allowedDeptIds.remove(id);
                }
            }
        }
        if (allowedDeptIds.isEmpty()) {
            Map<String, Object> empty = new HashMap<>(2);
            empty.put("totalElements", 0);
            empty.put("content", new ArrayList<>());
            return empty;
        }

        DeptQueryCriteria criteria = new DeptQueryCriteria();
        criteria.setIds(new ArrayList<>(allowedDeptIds));
        List<Dept> allowedDepts = deptMapper.findAll(criteria);
        return buildScopedTree(allowedDepts);
    }

    /**
     * 仅基于当前可见部门列表组装父子层级树，并按可见子节点数重写 {@code subCount}，避免前端对不可见子树显示展开箭头
     *
     * @param deptList 已按数据权限过滤后的可见部门列表
     * @return 包含 {@code totalElements} 与 {@code content} 的树形结构 Map
     */
    private Map<String, Object> buildScopedTree(List<Dept> deptList) {
        if (CollUtil.isEmpty(deptList)) {
            Map<String, Object> empty = new HashMap<>(2);
            empty.put("totalElements", 0);
            empty.put("content", new ArrayList<>());
            return empty;
        }
        Map<Long, Dept> byId = new LinkedHashMap<>();
        for (Dept dept : deptList) {
            dept.setChildren(null);
            dept.setSubCount(0);
            byId.put(dept.getId(), dept);
        }
        List<Dept> roots = new ArrayList<>();
        for (Dept dept : byId.values()) {
            Dept parent = dept.getPid() == null ? null : byId.get(dept.getPid());
            if (parent != null) {
                if (parent.getChildren() == null) {
                    parent.setChildren(new ArrayList<>());
                }
                parent.getChildren().add(dept);
                parent.setSubCount(parent.getChildren().size());
            } else {
                roots.add(dept);
            }
        }
        Map<String, Object> result = new HashMap<>(2);
        result.put("totalElements", byId.size());
        result.put("content", roots);
        return result;
    }

    /**
     * 将扁平部门列表组装为树形结构返回体
     *
     * @param deptList 部门列表
     * @return 包含 {@code totalElements} 与 {@code content} 的结果 Map
     */
    @Override
    public Object buildTree(List<Dept> deptList) {
        Set<Dept> trees = new LinkedHashSet<>();
        Set<Dept> depts = new LinkedHashSet<>();
        List<String> deptNames = deptList.stream().map(Dept::getName).collect(Collectors.toList());
        boolean isChild;
        for (Dept dept : deptList) {
            isChild = false;
            if (dept.getPid() == null) {
                trees.add(dept);
            }
            for (Dept it : deptList) {
                if (it.getPid() != null && dept.getId().equals(it.getPid())) {
                    isChild = true;
                    if (dept.getChildren() == null) {
                        dept.setChildren(new ArrayList<>());
                    }
                    dept.getChildren().add(it);
                }
            }
            if (isChild) {
                depts.add(dept);
            } else if (dept.getPid() != null) {
                Dept parent = findById(dept.getPid());
                if (parent == null || !deptNames.contains(parent.getName())) {
                    depts.add(dept);
                }
            }
        }

        if (CollectionUtil.isEmpty(trees)) {
            trees = depts;
        }
        Map<String, Object> map = new HashMap<>(2);
        map.put("totalElements", depts.size());
        map.put("content", CollectionUtil.isEmpty(trees) ? depts : trees);
        return map;
    }

    /**
     * 删除部门前校验是否存在关联用户或角色自定义数据权限引用
     *
     * @param depts 待删除的部门集合
     */
    @Override
    public void verification(Set<Dept> depts) {
        Set<Long> deptIds = depts.stream().map(Dept::getId).collect(Collectors.toSet());
        if (userMapper.countByDepts(deptIds) > 0) {
            throw new BadRequestException("所选部门存在用户关联，请解除后再试！");
        }
        if (roleDeptMapper.countByDeptIds(deptIds) > 0) {
            throw new BadRequestException("所选部门存在角色自定义数据权限关联，请解除后再试！");
        }
    }

    /**
     * 重新统计并回写指定部门的直接子部门数量
     *
     * @param deptId 部门 ID
     */
    private void updateSubCnt(Long deptId) {
        if (deptId != null) {
            int count = deptMapper.countByPid(deptId);
            deptMapper.updateSubCntById(count, deptId);
        }
    }

    /**
     * 对可见部门集合去重并提取当前视野内的顶层根节点，同时将每个节点的 {@code subCount} 修正为可见子节点数
     *
     * @param list 按数据权限查出的可见部门列表
     * @return 可见视野内的顶层部门列表
     */
    private List<Dept> deduplicationAndAdjustSubCount(List<Dept> list) {
        if (CollUtil.isEmpty(list)) {
            return Collections.emptyList();
        }
        Set<Long> visibleIds = list.stream().map(Dept::getId).collect(Collectors.toSet());
        Map<Long, Long> visibleChildCounts = list.stream()
                .filter(d -> d.getPid() != null)
                .collect(Collectors.groupingBy(Dept::getPid, Collectors.counting()));
        List<Dept> roots = new ArrayList<>();
        for (Dept dept : list) {
            dept.setSubCount(visibleChildCounts.getOrDefault(dept.getId(), 0L).intValue());
            if (dept.getPid() == null || !visibleIds.contains(dept.getPid())) {
                roots.add(dept);
            }
        }
        return roots;
    }

    /**
     * 清理缓存
     * @param id /
     */
    public void delCaches(Long id) {
        if (id != null) {
            redisUtils.del(CacheKey.DEPT_ID + id);
        }
    }
}

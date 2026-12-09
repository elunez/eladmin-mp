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
import vip.eladmin.system.auth.service.UserCacheManager;
import vip.eladmin.system.model.entity.Menu;
import vip.eladmin.system.model.entity.Role;
import vip.eladmin.system.model.entity.User;
import vip.eladmin.system.model.resp.MenuExportVo;
import vip.eladmin.system.model.resp.MenuMetaVo;
import vip.eladmin.system.model.resp.MenuVo;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.exception.EntityExistException;
import vip.eladmin.system.mapper.MenuMapper;
import vip.eladmin.system.mapper.RoleMenuMapper;
import vip.eladmin.system.mapper.UserMapper;
import vip.eladmin.system.service.MenuService;
import vip.eladmin.system.service.RoleService;
import vip.eladmin.system.model.query.MenuQueryCriteria;
import vip.eladmin.common.constant.CacheKey;
import vip.eladmin.common.constant.ElConstant;
import vip.eladmin.common.utils.ExcelUtil;
import vip.eladmin.common.utils.RedisUtils;
import vip.eladmin.common.utils.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * @author Zheng Jie
 */
@Service
@RequiredArgsConstructor
public class MenuServiceImpl extends ServiceImpl<MenuMapper, Menu> implements MenuService {

    private final MenuMapper menuMapper;
    private final RoleMenuMapper roleMenuMapper;
    private final UserMapper userMapper;
    private final RoleService roleService;
    private final RedisUtils redisUtils;
    private final UserCacheManager userCacheManager;

    private static final String HTTP_PRE = "http://";
    private static final String HTTPS_PRE = "https://";
    private static final String YES_STR = "是";
    private static final String NO_STR = "否";
    private static final String BAD_REQUEST = "外链必须以http://或者https://开头";
    
    @Override
    public List<Menu> queryAll(MenuQueryCriteria criteria, Boolean isQuery) throws Exception {
        if(Boolean.TRUE.equals(isQuery)){
            criteria.setPidIsNull(true);
            List<Field> fields = StringUtils.getAllFields(criteria.getClass(), new ArrayList<>());
            for (Field field : fields) {
                //设置对象的访问权限，保证对private的属性的访问
                field.setAccessible(true);
                Object val = field.get(criteria);
                if("pidIsNull".equals(field.getName())){
                    continue;
                }
                // 如果有查询条件，则不指定pidIsNull
                if (ObjectUtil.isNotNull(val)) {
                    criteria.setPidIsNull(null);
                    break;
                }
            }
        }
        return menuMapper.findAll(criteria);
    }

    @Override
    public Menu findById(long id) {
        String key = CacheKey.MENU_ID + id;
        Menu menu = redisUtils.get(key, Menu.class);
        if(menu == null){
            menu = getById(id);
            redisUtils.set(key, menu, 1, TimeUnit.DAYS);
        }
        return menu;
    }

    /**
     * 用户角色改变时需清理缓存
     * @param currentUserId /
     * @return /
     */
    @Override
    public List<Menu> findByUser(Long currentUserId) {
        String key = CacheKey.MENU_USER + currentUserId;
        List<Menu> menus = redisUtils.getList(key, Menu.class);
        if (CollUtil.isEmpty(menus)){
            List<Role> roles = roleService.findByUsersId(currentUserId);
            boolean isSuperAdmin = roles != null && roles.stream()
                    .anyMatch(role -> role != null && Role.isSuperAdminCode(role.getCode()));
            if (isSuperAdmin) {
                menus = menuMapper.findByTypeNotOrderByMenuSortAsc(2);
            } else {
                Set<Long> roleIds = roles.stream().map(Role::getId).collect(Collectors.toSet());
                if (CollUtil.isEmpty(roleIds)) {
                    return Collections.emptyList();
                }
                menus = new ArrayList<>(menuMapper.findByRoleIdsAndTypeNot(roleIds, 2));
            }
            redisUtils.set(key, menus, 1, TimeUnit.DAYS);
        }
        return menus;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void create(Menu resources) {
        validatePermission(resources.getPermission());
        if(menuMapper.findByTitle(resources.getTitle()) != null){
            throw new EntityExistException(Menu.class,"title",resources.getTitle());
        }
        if(StringUtils.isNotBlank(resources.getComponentName())){
            if(menuMapper.findByComponentName(resources.getComponentName()) != null){
                throw new EntityExistException(Menu.class,"componentName",resources.getComponentName());
            }
        }
        if (Long.valueOf(0L).equals(resources.getPid())) {
            resources.setPid(null);
        }
        if(resources.getIFrame()){
            if (!(resources.getPath().toLowerCase().startsWith(HTTP_PRE)||resources.getPath().toLowerCase().startsWith(HTTPS_PRE))) {
                throw new BadRequestException(BAD_REQUEST);
            }
        }
        // 初始子节点数目为 0（须在落库前赋值）
        resources.setSubCount(0);
        save(resources);
        // 更新父节点菜单数目
        updateSubCnt(resources.getPid());
        clearSuperAdminMenuCaches();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Menu resources) {
        if(resources.getId().equals(resources.getPid())) {
            throw new BadRequestException("上级不能为自己");
        }
        validatePermission(resources.getPermission());
        Menu menu = getById(resources.getId());
        if (menu == null) {
            throw new BadRequestException("菜单不存在");
        }
        if(resources.getIFrame()){
            if (!(resources.getPath().toLowerCase().startsWith(HTTP_PRE)||resources.getPath().toLowerCase().startsWith(HTTPS_PRE))) {
                throw new BadRequestException(BAD_REQUEST);
            }
        }
        Menu menu1 = menuMapper.findByTitle(resources.getTitle());

        if(menu1 != null && !menu1.getId().equals(menu.getId())){
            throw new EntityExistException(Menu.class,"title",resources.getTitle());
        }

        if (Long.valueOf(0L).equals(resources.getPid())) {
            resources.setPid(null);
        }

        Long parentId = resources.getPid();
        Set<Long> visited = new HashSet<>();
        while (parentId != null && parentId != 0L) {
            if (parentId.equals(resources.getId()) || !visited.add(parentId)) {
                throw new BadRequestException("菜单上级不能形成循环");
            }
            Menu parent = getById(parentId);
            if (parent == null) {
                break;
            }
            parentId = parent.getPid();
        }

        // 记录的父节点ID
        Long oldPid = menu.getPid();
        Long newPid = resources.getPid();

        if(StringUtils.isNotBlank(resources.getComponentName())){
            menu1 = menuMapper.findByComponentName(resources.getComponentName());
            if(menu1 != null && !menu1.getId().equals(menu.getId())){
                throw new EntityExistException(Menu.class,"componentName",resources.getComponentName());
            }
        }
        menu.setTitle(resources.getTitle());
        menu.setComponent(resources.getComponent());
        menu.setPath(resources.getPath());
        menu.setIcon(resources.getIcon());
        menu.setIFrame(resources.getIFrame());
        menu.setPid(resources.getPid());
        menu.setMenuSort(resources.getMenuSort());
        menu.setCache(resources.getCache());
        menu.setHidden(resources.getHidden());
        menu.setComponentName(resources.getComponentName());
        menu.setPermission(resources.getPermission());
        menu.setType(resources.getType());
        saveOrUpdate(menu);
        // 计算父级菜单节点数目
        updateSubCnt(oldPid);
        updateSubCnt(newPid);
        // 清理缓存
        delCaches(resources.getId());
    }

    @Override
    public Set<Menu> getChildMenus(List<Menu> menuList, Set<Menu> menuSet) {
        for (Menu menu : menuList) {
            if (!menuSet.add(menu)) {
                continue;
            }
            List<Menu> menus = menuMapper.findByPidOrderByMenuSort(menu.getId());
            if(CollUtil.isNotEmpty(menus)){
                getChildMenus(menus, menuSet);
            }
        }
        return menuSet;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Set<Menu> menuSet) {
        for (Menu menu : menuSet) {
            // 清理缓存
            delCaches(menu.getId());
            roleMenuMapper.deleteByMenuId(menu.getId());
            menuMapper.deleteById(menu.getId());
            updateSubCnt(menu.getPid());
        }
    }

    @Override
    public List<Menu> getMenus(Long pid) {
        List<Menu> menus;
        if(pid != null && !pid.equals(0L)){
            menus = menuMapper.findByPidOrderByMenuSort(pid);
        } else {
            menus = menuMapper.findByPidIsNullOrderByMenuSort();
        }
        return menus;
    }

    @Override
    public List<Menu> getSuperior(Menu menu, List<Menu> menus) {
        Set<Long> visited = new HashSet<>();
        while (menu.getPid() != null) {
            Long parentId = menu.getPid();
            if (!visited.add(parentId)) {
                throw new BadRequestException("菜单上级存在循环");
            }
            menus.addAll(menuMapper.findByPidOrderByMenuSort(parentId));
            menu = findById(parentId);
        }
        menus.addAll(menuMapper.findByPidIsNullOrderByMenuSort());
        return menus;
    }

    @Override
    public List<Menu> buildTree(List<Menu> menus) {
        List<Menu> trees = new ArrayList<>();
        Set<Long> ids = new HashSet<>();
        for (Menu menu : menus) {
            if (menu.getPid() == null) {
                trees.add(menu);
            }
            for (Menu it : menus) {
                if (menu.getId().equals(it.getPid())) {
                    if (menu.getChildren() == null) {
                        menu.setChildren(new ArrayList<>());
                    }
                    menu.getChildren().add(it);
                    ids.add(it.getId());
                }
            }
        }
        if (CollUtil.isEmpty(trees)) {
            trees = menus.stream().filter(s -> !ids.contains(s.getId())).collect(Collectors.toList());
        }
        return trees;
    }

    @Override
    public List<MenuVo> buildMenus(List<Menu> menus) {
        List<MenuVo> list = new LinkedList<>();
        menus.forEach(menu -> {
                    if (menu!=null){
                        List<Menu> menuList = menu.getChildren();
                        MenuVo menuVo = new MenuVo();
                        menuVo.setName(ObjectUtil.isNotEmpty(menu.getComponentName())  ? menu.getComponentName() : menu.getTitle());
                        // 一级目录需要加斜杠，不然会报警告
                        menuVo.setPath(menu.getPid() == null ? "/" + menu.getPath() :menu.getPath());
                        menuVo.setHidden(menu.getHidden());
                        // 如果不是外链
                        if(!menu.getIFrame()){
                            if(menu.getPid() == null){
                                menuVo.setComponent(StringUtils.isEmpty(menu.getComponent())?"Layout":menu.getComponent());
                                // 如果不是一级菜单，并且菜单类型为目录，则代表是多级菜单
                            }else if(menu.getType() == 0){
                                menuVo.setComponent(StringUtils.isEmpty(menu.getComponent())?"ParentView":menu.getComponent());
                            }else if(StringUtils.isNoneBlank(menu.getComponent())){
                                menuVo.setComponent(menu.getComponent());
                            }
                        }
                        menuVo.setMeta(new MenuMetaVo(menu.getTitle(),menu.getIcon(),!menu.getCache()));
                        if(CollectionUtil.isNotEmpty(menuList)){
                            menuVo.setAlwaysShow(true);
                            menuVo.setRedirect("noredirect");
                            menuVo.setChildren(buildMenus(menuList));
                            // 处理是一级菜单并且没有子菜单的情况
                        } else if(menu.getPid() == null){
                            MenuVo menuVo1 = getMenuVo(menu, menuVo);
                            menuVo.setName(null);
                            menuVo.setMeta(null);
                            menuVo.setComponent("Layout");
                            List<MenuVo> list1 = new ArrayList<>();
                            list1.add(menuVo1);
                            menuVo.setChildren(list1);
                        }
                        list.add(menuVo);
                    }
                }
        );
        return list;
    }

    @Override
    public void download(List<Menu> menus, HttpServletResponse response) throws IOException {
        List<MenuExportVo> list = new ArrayList<>();
        for (Menu menu : menus) {
            MenuExportVo vo = new MenuExportVo();
            vo.setTitle(menu.getTitle());
            vo.setType(menu.getType() == null || menu.getType() == 0 ? "目录" : menu.getType() == 1 ? "菜单" : "按钮");
            vo.setPermission(menu.getPermission());
            vo.setIFrame(Boolean.TRUE.equals(menu.getIFrame()) ? YES_STR : NO_STR);
            vo.setVisible(Boolean.TRUE.equals(menu.getHidden()) ? NO_STR : YES_STR);
            vo.setCache(Boolean.TRUE.equals(menu.getCache()) ? YES_STR : NO_STR);
            vo.setCreateTime(menu.getCreateTime());
            list.add(vo);
        }
        ExcelUtil.exportExcel(list, MenuExportVo.class, response);
    }

    /**
     * 校验菜单权限标识合法性，禁止使用系统内置超级管理员保留标识或 {@code ROLE_} 前缀
     *
     * @param permission 菜单权限标识
     */
    private void validatePermission(String permission) {
        if (StringUtils.isNotBlank(permission)) {
            String trimmed = permission.trim();
            if ("admin".equalsIgnoreCase(trimmed)
                    || ElConstant.SUPER_ADMIN_ROLE.equalsIgnoreCase(trimmed)
                    || trimmed.toUpperCase(Locale.ROOT).startsWith(ElConstant.ROLE_PREFIX)) {
                throw new BadRequestException("权限标识不能使用系统保留值或以 ROLE_ 开头");
            }
        }
    }

    /**
     * 清理全部超级管理员用户的菜单缓存，确保新增/变更/删除菜单后超管侧边栏实时生效
     */
    private void clearSuperAdminMenuCaches() {
        List<Long> superAdminIds = userMapper.findIdsByRoleCode(ElConstant.SUPER_ADMIN_ROLE);
        if (CollUtil.isNotEmpty(superAdminIds)) {
            redisUtils.delByKeys(CacheKey.MENU_USER, new HashSet<>(superAdminIds));
        }
    }

    private void updateSubCnt(Long menuId){
        if(menuId != null){
            int count = menuMapper.countByPid(menuId);
            menuMapper.updateSubCntById(count, menuId);
        }
    }

    /**
     * 清理缓存
     * @param id 菜单ID
     */
    public void delCaches(Long id){
        List<User> users = userMapper.findByMenuId(id);
        Set<Long> userIds = users.stream().map(User::getId).collect(Collectors.toSet());
        redisUtils.del(CacheKey.MENU_ID + id);
        redisUtils.delByKeys(CacheKey.MENU_USER, userIds);
        redisUtils.delByKeys(CacheKey.ROLE_AUTH, userIds);
        users.forEach(user -> userCacheManager.cleanUserCache(user.getUsername()));
        // 清除 Role 缓存
        List<Role> roles = roleService.findByMenuId(id);
        redisUtils.delByKeys(CacheKey.ROLE_ID, roles.stream().map(Role::getId).collect(Collectors.toSet()));
        clearSuperAdminMenuCaches();
    }

    /**
     * 获取 MenuVo
     * @param menu /
     * @param menuVo /
     * @return /
     */
    private static MenuVo getMenuVo(Menu menu, MenuVo menuVo) {
        MenuVo menuVo1 = new MenuVo();
        menuVo1.setMeta(menuVo.getMeta());
        // 非外链
        if(!menu.getIFrame()){
            menuVo1.setPath("index");
            menuVo1.setName(menuVo.getName());
            menuVo1.setComponent(menuVo.getComponent());
        } else {
            menuVo1.setPath(menu.getPath());
        }
        return menuVo1;
    }
}

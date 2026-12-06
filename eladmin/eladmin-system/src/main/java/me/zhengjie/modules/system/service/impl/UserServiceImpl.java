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
package me.zhengjie.modules.system.service.impl;

import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import me.zhengjie.config.properties.FileProperties;
import me.zhengjie.exception.BadRequestException;
import me.zhengjie.exception.EntityExistException;
import me.zhengjie.modules.security.service.OnlineUserService;
import me.zhengjie.modules.security.service.UserCacheManager;
import me.zhengjie.modules.system.domain.Job;
import me.zhengjie.modules.system.domain.Role;
import me.zhengjie.modules.system.domain.User;
import me.zhengjie.modules.system.domain.dto.PasswordResetResult;
import me.zhengjie.modules.system.domain.dto.UserQueryCriteria;
import me.zhengjie.modules.system.mapper.RoleMapper;
import me.zhengjie.modules.system.mapper.UserJobMapper;
import me.zhengjie.modules.system.mapper.UserMapper;
import me.zhengjie.modules.system.mapper.UserRoleMapper;
import me.zhengjie.modules.system.service.AuthorizationService;
import me.zhengjie.modules.system.service.UserService;
import me.zhengjie.utils.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import javax.servlet.http.HttpServletResponse;
import javax.validation.constraints.NotBlank;
import java.io.File;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 用户业务服务实现
 *
 * @author Zheng Jie
 * @date 2018-11-23
 */
@Service
@RequiredArgsConstructor
public class UserServiceImpl extends ServiceImpl<UserMapper, User> implements UserService {

    private static final List<String> AVATAR_EXTENSIONS = Arrays.asList("gif", "jpg", "png", "jpeg");

    private static final SecureRandom PASSWORD_RANDOM = new SecureRandom();

    private final UserMapper userMapper;
    private final UserJobMapper userJobMapper;
    private final UserRoleMapper userRoleMapper;
    private final RoleMapper roleMapper;
    private final AuthorizationService authorizationService;
    private final FileProperties properties;
    private final RedisUtils redisUtils;
    private final UserCacheManager userCacheManager;
    private final OnlineUserService onlineUserService;
    private final PasswordEncoder passwordEncoder;

    /**
     * 按条件分页查询用户（数据权限过滤由 {@link UserMapper} 上的 {@code @DataScope} 拦截器自动注入）
     *
     * @param criteria 查询条件
     * @param page     分页参数
     * @return 用户分页结果
     */
    @Override
    public PageResult<User> queryAll(UserQueryCriteria criteria, Page<Object> page) {
        criteria.setOffset(page.offset());
        List<User> users = userMapper.findAll(criteria);
        Long total = userMapper.countAll(criteria);
        return PageUtil.toPage(users, total);
    }

    /**
     * 按条件查询全部匹配用户（不分页，供导出使用，受 {@code @DataScope} 数据权限约束）
     *
     * @param criteria 查询条件
     * @return 用户列表
     */
    @Override
    public List<User> queryAll(UserQueryCriteria criteria) {
        criteria.setOffset(null);
        return userMapper.findAll(criteria);
    }

    /**
     * 按用户 ID 查询详情（优先走 Redis 缓存）
     *
     * @param id 用户 ID
     * @return 用户信息
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public User findById(long id) {
        String key = CacheKey.USER_ID + id;
        User user = redisUtils.get(key, User.class);
        if (user == null) {
            user = getById(id);
            if (user != null) {
                redisUtils.set(key, user, 1, TimeUnit.DAYS);
            }
        }
        return user;
    }

    /**
     * 新增用户，先校验部门操作范围、可选初始角色白名单以及用户名/邮箱/手机号唯一性，再落库关联表
     *
     * @param resources 待新增的用户对象
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void create(User resources) {
        User operator = authorizationService.getCurrentOperator();
        authorizationService.checkUserCreate(operator, resources);
        resources.setDeptId(resources.getDept().getId());
        if (userMapper.findByUsername(resources.getUsername()) != null) {
            throw new EntityExistException(User.class, "username", resources.getUsername());
        }
        if (userMapper.findByEmail(resources.getEmail()) != null) {
            throw new EntityExistException(User.class, "email", resources.getEmail());
        }
        if (userMapper.findByPhone(resources.getPhone()) != null) {
            throw new EntityExistException(User.class, "phone", resources.getPhone());
        }
        resources.setIsAdmin(false);
        save(resources);
        if (CollUtil.isNotEmpty(resources.getJobs())) {
            userJobMapper.insertData(resources.getId(), resources.getJobs());
        }
        if (CollUtil.isNotEmpty(resources.getRoles())) {
            userRoleMapper.insertData(resources.getId(), resources.getRoles());
        }
    }

    /**
     * 更新用户基础信息与岗位关联（不修改角色），校验部门范围、白名单及唯一性，禁用时强制下线并清理缓存
     *
     * @param resources 待更新的用户信息
     * @throws Exception 更新过程中发生异常时抛出
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(User resources) throws Exception {
        User user = getById(resources.getId());
        if (user == null) {
            throw new BadRequestException("用户不存在");
        }
        User operator = authorizationService.getCurrentOperator();
        List<Role> targetRoles = roleMapper.findByUserId(user.getId());
        authorizationService.checkUserUpdate(operator, user, targetRoles, resources);

        String previousUsername = user.getUsername();
        User user1 = userMapper.findByUsername(resources.getUsername());
        User user2 = userMapper.findByEmail(resources.getEmail());
        User user3 = userMapper.findByPhone(resources.getPhone());
        if (user1 != null && !user.getId().equals(user1.getId())) {
            throw new EntityExistException(User.class, "username", resources.getUsername());
        }
        if (user2 != null && !user.getId().equals(user2.getId())) {
            throw new EntityExistException(User.class, "email", resources.getEmail());
        }
        if (user3 != null && !user.getId().equals(user3.getId())) {
            throw new EntityExistException(User.class, "phone", resources.getPhone());
        }
        // 如果用户被禁用，则清除用户登录信息
        if (!Boolean.TRUE.equals(resources.getEnabled())) {
            onlineUserService.kickOutForUsername(previousUsername);
        }
        user.setDeptId(resources.getDept().getId());
        user.setUsername(resources.getUsername());
        user.setEmail(resources.getEmail());
        user.setEnabled(resources.getEnabled());
        user.setDept(resources.getDept());
        user.setJobs(resources.getJobs());
        user.setPhone(resources.getPhone());
        user.setNickName(resources.getNickName());
        user.setGender(resources.getGender());
        saveOrUpdate(user);
        // 更新用户岗位（角色分配走独立的 assignRoles 接口）
        if (resources.getJobs() != null) {
            userJobMapper.deleteByUserId(resources.getId());
            if (!resources.getJobs().isEmpty()) {
                userJobMapper.insertData(resources.getId(), resources.getJobs());
            }
        }
        // 清除缓存
        delCaches(user.getId(), user.getUsername());
        if (!Objects.equals(previousUsername, user.getUsername())) {
            flushCache(previousUsername);
        }
    }

    /**
     * 独立分配用户角色，校验操作人的角色分配权限与白名单后替换角色绑定并刷新权限缓存
     *
     * @param userId  目标用户 ID
     * @param roleIds 新的角色 ID 集合（传空集合表示清空角色）
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void assignRoles(Long userId, Set<Long> roleIds) {
        User user = getById(userId);
        if (user == null) {
            throw new BadRequestException("用户不存在");
        }
        User operator = authorizationService.getCurrentOperator();
        List<Role> existingRoles = roleMapper.findByUserId(userId);
        authorizationService.checkUserAssignRoles(operator, user, existingRoles, roleIds);

        userRoleMapper.deleteByUserId(userId);
        if (CollUtil.isNotEmpty(roleIds)) {
            Set<Role> roleSet = roleIds.stream().map(id -> {
                Role role = new Role();
                role.setId(id);
                return role;
            }).collect(Collectors.toCollection(LinkedHashSet::new));
            userRoleMapper.insertData(userId, roleSet);
        }
        redisUtils.del(CacheKey.MENU_USER + userId);
        redisUtils.del(CacheKey.ROLE_AUTH + userId);
        redisUtils.del(CacheKey.ROLE_USER + userId);
        delCaches(user.getId(), user.getUsername());
    }

    /**
     * 个人中心自助修改昵称、手机号与性别
     *
     * @param resources 待修改的个人资料
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateCenter(User resources) {
        User user = getById(resources.getId());
        User user1 = userMapper.findByPhone(resources.getPhone());
        if (user1 != null && !user.getId().equals(user1.getId())) {
            throw new EntityExistException(User.class, "phone", resources.getPhone());
        }
        user.setNickName(resources.getNickName());
        user.setPhone(resources.getPhone());
        user.setGender(resources.getGender());
        saveOrUpdate(user);
        delCaches(user.getId(), user.getUsername());
    }

    /**
     * 批量删除用户，校验操作权限与白名单后清理缓存、强制下线并级联删除岗位与角色关联
     *
     * @param ids 待删除的用户 ID 集合
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Set<Long> ids) {
        if (ids == null || ids.isEmpty() || ids.stream().anyMatch(Objects::isNull)) {
            throw new BadRequestException("请选择需要删除的用户");
        }
        List<User> targets = userMapper.selectBatchIds(ids);
        if (targets.size() != ids.size()) {
            throw new BadRequestException("所选用户不存在或已被删除");
        }
        User operator = authorizationService.getCurrentOperator();
        authorizationService.checkUserDelete(operator, targets);

        for (User user : targets) {
            delCaches(user.getId(), user.getUsername());
            redisUtils.del(CacheKey.MENU_USER + user.getId());
            redisUtils.del(CacheKey.ROLE_AUTH + user.getId());
            redisUtils.del(CacheKey.ROLE_USER + user.getId());
            onlineUserService.kickOutForUsername(user.getUsername());
        }
        userMapper.deleteBatchIds(ids);
        userJobMapper.deleteByUserIds(ids);
        userRoleMapper.deleteByUserIds(ids);
    }

    /**
     * 按用户名查询用户信息
     *
     * @param userName 用户名
     * @return 用户对象
     */
    @Override
    public User findByName(String userName) {
        return userMapper.findByUsername(userName);
    }

    /**
     * 按用户名加载登录认证所需用户数据
     *
     * @param userName 用户名
     * @return 用户对象
     */
    @Override
    public User getLoginData(String userName) {
        return userMapper.findByUsername(userName);
    }

    /**
     * 更新指定用户密码并刷新登录缓存
     *
     * @param username 用户名
     * @param pass     加密后的新密码
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updatePass(String username, String pass) {
        userMapper.updatePass(username, pass, new Date());
        flushCache(username);
    }

    /**
     * 批量重置目标用户密码为高强度随机密码，清理缓存、强制下线并返回各账号的一次性明文新密码
     *
     * @param ids 待重置密码的用户 ID 集合
     * @return 各账号重置结果列表
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<PasswordResetResult> resetPwd(Set<Long> ids) {
        if (ids == null || ids.isEmpty() || ids.stream().anyMatch(Objects::isNull)) {
            throw new BadRequestException("请选择需要重置密码的用户");
        }
        List<User> users = userMapper.selectBatchIds(ids);
        if (users.size() != ids.size()) {
            throw new BadRequestException("没有权限重置所选用户的密码");
        }
        User operator = authorizationService.getCurrentOperator();
        authorizationService.checkUserResetPwd(operator, users);

        Date resetTime = new Date();
        List<PasswordResetResult> result = new ArrayList<>(users.size());
        for (User user : users) {
            byte[] random = new byte[18];
            PASSWORD_RANDOM.nextBytes(random);
            String password = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
            if (userMapper.resetPwd(user.getId(), passwordEncoder.encode(password), resetTime) != 1) {
                throw new BadRequestException("用户状态已变更，请刷新后重试");
            }
            result.add(new PasswordResetResult(user.getUsername(), password));
        }
        users.forEach(user -> {
            delCaches(user.getId(), user.getUsername());
            onlineUserService.kickOutForUsername(user.getUsername());
        });
        return result;
    }

    /**
     * 上传并替换当前登录用户头像，校验文件大小与扩展名后删除旧头像文件
     *
     * @param multipartFile 上传的头像文件
     * @return 包含新头像文件名的结果 Map
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, String> updateAvatar(MultipartFile multipartFile) {
        FileUtil.checkSize(properties.getAvatarMaxSize(), multipartFile.getSize());
        String filename = multipartFile.getOriginalFilename();
        int extensionStart = filename == null ? -1 : filename.lastIndexOf('.');
        if (extensionStart <= 0
                || !AVATAR_EXTENSIONS.contains(filename.substring(extensionStart + 1).toLowerCase(Locale.ROOT))) {
            throw new BadRequestException("文件格式错误，仅支持 gif jpg png jpeg 格式");
        }
        User user = userMapper.findByUsername(SecurityUtils.getCurrentUsername());
        String oldPath = user.getAvatarPath();
        File file = FileUtil.upload(multipartFile, properties.getPath().getAvatar());
        user.setAvatarPath(file.getPath());
        user.setAvatarName(file.getName());
        saveOrUpdate(user);
        if (StringUtils.isNotBlank(oldPath)) {
            FileUtil.del(oldPath);
        }
        @NotBlank String username = user.getUsername();
        flushCache(username);
        return new HashMap<String, String>(1) {{
            put("avatar", file.getName());
        }};
    }

    /**
     * 更新指定用户邮箱并刷新登录缓存
     *
     * @param username 用户名
     * @param email    新邮箱地址
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateEmail(String username, String email) {
        userMapper.updateEmail(username, email);
        flushCache(username);
    }

    /**
     * 将用户列表导出为 Excel
     *
     * @param users    待导出的用户列表
     * @param response HTTP 响应对象
     * @throws IOException 写入响应流失败时抛出
     */
    @Override
    public void download(List<User> users, HttpServletResponse response) throws IOException {
        List<Map<String, Object>> list = new ArrayList<>();
        for (User user : users) {
            List<String> roles = user.getRoles() == null ? Collections.emptyList()
                    : user.getRoles().stream().map(Role::getName).collect(Collectors.toList());
            List<String> jobs = user.getJobs() == null ? Collections.emptyList()
                    : user.getJobs().stream().map(Job::getName).collect(Collectors.toList());
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("用户名", user.getUsername());
            map.put("角色", roles);
            map.put("部门", user.getDept() == null ? "" : user.getDept().getName());
            map.put("岗位", jobs);
            map.put("邮箱", user.getEmail());
            map.put("状态", Boolean.TRUE.equals(user.getEnabled()) ? "启用" : "禁用");
            map.put("手机号码", user.getPhone());
            map.put("修改密码的时间", user.getPwdResetTime());
            map.put("创建日期", user.getCreateTime());
            list.add(map);
        }
        FileUtil.downloadExcel(list, response);
    }

    /**
     * 清理缓存
     *
     * @param id /
     */
    public void delCaches(Long id, String username) {
        redisUtils.del(CacheKey.USER_ID + id);
        flushCache(username);
    }

    /**
     * 清理 登陆时 用户缓存信息
     *
     * @param username /
     */
    private void flushCache(String username) {
        userCacheManager.cleanUserCache(username);
    }
}

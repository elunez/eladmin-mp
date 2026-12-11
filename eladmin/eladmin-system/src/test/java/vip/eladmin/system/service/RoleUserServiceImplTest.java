package vip.eladmin.system.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import vip.eladmin.common.constant.CacheKey;
import vip.eladmin.common.constant.ElConstant;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.model.ActionDataScope;
import vip.eladmin.common.model.PageResult;
import vip.eladmin.common.utils.RedisUtils;
import vip.eladmin.system.auth.service.UserCacheManager;
import vip.eladmin.system.mapper.RoleMapper;
import vip.eladmin.system.mapper.UserMapper;
import vip.eladmin.system.mapper.UserRoleMapper;
import vip.eladmin.system.model.entity.Role;
import vip.eladmin.system.model.entity.User;
import vip.eladmin.system.model.query.RoleUserQueryCriteria;
import vip.eladmin.system.model.resp.RoleUserVo;
import vip.eladmin.system.service.impl.RoleUserServiceImpl;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * {@link RoleUserServiceImpl} 角色反查用户、批量分配/取消授权与安全约束单元测试
 */
@ExtendWith(MockitoExtension.class)
class RoleUserServiceImplTest {

    @Mock
    private RoleMapper roleMapper;
    @Mock
    private UserMapper userMapper;
    @Mock
    private UserRoleMapper userRoleMapper;
    @Mock
    private AuthorizationService authorizationService;
    @Mock
    private RedisUtils redisUtils;
    @Mock
    private UserCacheManager userCacheManager;

    private RoleUserServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new RoleUserServiceImpl(
                roleMapper, userMapper, userRoleMapper, authorizationService, redisUtils, userCacheManager);
    }

    @Test
    void queryAllocatedUsersShortCircuitsWhenNoUserScope() {
        Role role = role(2L, "普通用户", "user");
        when(roleMapper.findById(2L)).thenReturn(role);
        User operator = user(10L, "deptAdmin", 5L, true);
        when(authorizationService.getCurrentOperator()).thenReturn(operator);
        when(authorizationService.isAdmin(operator)).thenReturn(false);
        when(authorizationService.resolveScope(operator, DataScopePermissions.USER_LIST))
                .thenReturn(ActionDataScope.denied(DataScopePermissions.USER_LIST, 10L));
        when(authorizationService.resolveScope(operator, DataScopePermissions.USER_ASSIGN_ROLE))
                .thenReturn(ActionDataScope.denied(DataScopePermissions.USER_ASSIGN_ROLE, 10L));

        PageResult<RoleUserVo> result = service.queryAllocatedUsers(2L, new RoleUserQueryCriteria());

        assertEquals(0L, result.getTotalElements());
        assertTrue(result.getContent().isEmpty());
        verify(userMapper, never()).countAllocatedUsersByRole(any(), any(), any());
    }

    @Test
    void queryUnallocatedUsersRejectsOutOfWhitelistRoleForNonAdmin() {
        Role adminRole = role(1L, "超级管理员", ElConstant.SUPER_ADMIN_ROLE);
        when(roleMapper.findById(1L)).thenReturn(adminRole);
        User operator = user(10L, "deptAdmin", 5L, true);
        when(authorizationService.getCurrentOperator()).thenReturn(operator);
        when(authorizationService.isAdmin(operator)).thenReturn(false);
        when(authorizationService.getAssignableRoleIds(operator)).thenReturn(Collections.singleton(2L));

        assertThrows(BadRequestException.class,
                () -> service.queryUnallocatedUsers(1L, new RoleUserQueryCriteria()));
    }

    @Test
    void assignUsersAppendsRoleAndEvictsAllUserAndRoleCaches() {
        Role role = role(3L, "审计员", "auditor");
        when(roleMapper.findById(3L)).thenReturn(role);
        User operator = user(1L, "admin", 2L, true);
        when(authorizationService.getCurrentOperator()).thenReturn(operator);

        User u1 = user(11L, "alice", 2L, true);
        User u2 = user(12L, "bob", 2L, true);
        Set<Long> userIds = new LinkedHashSet<>(Arrays.asList(11L, 12L));
        when(userMapper.selectBatchIds(userIds)).thenReturn(Arrays.asList(u1, u2));

        Role existingRole = role(2L, "普通用户", "user");
        when(roleMapper.findByUserId(11L)).thenReturn(Collections.singletonList(existingRole));
        when(roleMapper.findByUserId(12L)).thenReturn(Arrays.asList(existingRole, role));

        service.assignUsers(3L, userIds);

        Set<Long> expectedForU1 = new LinkedHashSet<>(Arrays.asList(2L, 3L));
        verify(authorizationService).checkUserAssignRoles(eq(operator), eq(u1), anyList(), eq(expectedForU1));
        verify(userRoleMapper).insertUsersForRole(3L, Collections.singleton(11L));
        verify(redisUtils).del(CacheKey.ROLE_ID + 3L);
        verify(redisUtils).del(CacheKey.MENU_USER + 11L);
        verify(redisUtils).del(CacheKey.ROLE_AUTH + 11L);
        verify(redisUtils).del(CacheKey.ROLE_USER + 11L);
        verify(redisUtils).del(CacheKey.USER_ID + 11L);
        verify(userCacheManager).cleanUserCache("alice");
        verify(userCacheManager, never()).cleanUserCache("bob");
    }

    @Test
    void cancelUsersBlocksRemovingLastEnabledSuperAdminsInBatch() {
        Role superRole = role(1L, "超级管理员", ElConstant.SUPER_ADMIN_ROLE);
        when(roleMapper.findById(1L)).thenReturn(superRole);
        User operator = user(99L, "root", 2L, true);
        when(authorizationService.getCurrentOperator()).thenReturn(operator);

        User s1 = user(1L, "admin1", 2L, true);
        User s2 = user(2L, "admin2", 2L, true);
        Set<Long> ids = new LinkedHashSet<>(Arrays.asList(1L, 2L));
        when(userMapper.selectBatchIds(ids)).thenReturn(Arrays.asList(s1, s2));
        when(roleMapper.findByUserId(1L)).thenReturn(Collections.singletonList(superRole));
        when(roleMapper.findByUserId(2L)).thenReturn(Collections.singletonList(superRole));
        when(userMapper.countEnabledByRoleCode(ElConstant.SUPER_ADMIN_ROLE)).thenReturn(2);

        assertThrows(BadRequestException.class, () -> service.cancelUsers(1L, ids));
        verify(userRoleMapper, never()).deleteByRoleIdAndUserIds(any(), any());
    }

    @Test
    void cancelUsersRemovesRoleAndDelegatesToAuthorizationService() {
        Role role = role(2L, "普通用户", "user");
        when(roleMapper.findById(2L)).thenReturn(role);
        User operator = user(10L, "deptAdmin", 5L, true);
        when(authorizationService.getCurrentOperator()).thenReturn(operator);

        User target = user(20L, "member", 5L, true);
        Set<Long> ids = Collections.singleton(20L);
        when(userMapper.selectBatchIds(ids)).thenReturn(Collections.singletonList(target));
        when(roleMapper.findByUserId(20L)).thenReturn(Collections.singletonList(role));

        service.cancelUsers(2L, ids);

        verify(authorizationService).checkUserAssignRoles(
                eq(operator), eq(target), anyList(), eq(Collections.emptySet()));
        verify(userRoleMapper).deleteByRoleIdAndUserIds(2L, ids);
        verify(redisUtils).del(CacheKey.ROLE_ID + 2L);
        verify(redisUtils).del(CacheKey.MENU_USER + 20L);
        verify(redisUtils).del(CacheKey.ROLE_AUTH + 20L);
        verify(redisUtils).del(CacheKey.ROLE_USER + 20L);
        verify(redisUtils).del(CacheKey.USER_ID + 20L);
        verify(userCacheManager).cleanUserCache("member");
    }

    private Role role(Long id, String name, String code) {
        Role r = new Role();
        r.setId(id);
        r.setName(name);
        r.setCode(code);
        return r;
    }

    private User user(Long id, String username, Long deptId, boolean enabled) {
        User u = new User();
        u.setId(id);
        u.setUsername(username);
        u.setDeptId(deptId);
        u.setEnabled(enabled);
        return u;
    }
}

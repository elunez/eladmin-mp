package vip.eladmin.system.service;

import vip.eladmin.common.constant.ElConstant;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.system.model.entity.Dept;
import vip.eladmin.system.model.entity.Menu;
import vip.eladmin.system.model.entity.Role;
import vip.eladmin.system.model.entity.User;
import vip.eladmin.system.mapper.DeptMapper;
import vip.eladmin.system.mapper.RoleDeptMapper;
import vip.eladmin.system.mapper.RoleMapper;
import vip.eladmin.system.mapper.UserMapper;
import vip.eladmin.system.service.impl.AuthorizationServiceImpl;
import vip.eladmin.common.model.ActionDataScope;
import vip.eladmin.common.enums.DataScopeEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 角色级数据范围 + 按操作码筛角色合并 + 角色表 assignable_role_ids 白名单核心验收单测
 */
class AuthorizationServiceImplTest {

    private UserMapper userMapper;
    private RoleMapper roleMapper;
    private DeptMapper deptMapper;
    private RoleDeptMapper roleDeptMapper;
    private AuthorizationServiceImpl service;

    @BeforeEach
    void setUp() {
        userMapper = mock(UserMapper.class);
        roleMapper = mock(RoleMapper.class);
        deptMapper = mock(DeptMapper.class);
        roleDeptMapper = mock(RoleDeptMapper.class);
        service = new AuthorizationServiceImpl(userMapper, roleMapper, deptMapper, roleDeptMapper);
    }

    @Test
    void companyReadOnlyPlusDeptEditDoesNotLeakAllIntoWriteOperations() {
        User operator = user(10L, "deptMgr", 2L, false);
        Role readAllRole = role(101L, "全公司只读", DataScopeEnum.ALL, null, DataScopePermissions.USER_LIST, "order:list");
        Role deptEditRole = role(102L, "本部门编辑", DataScopeEnum.DEPT, "200", DataScopePermissions.USER_EDIT, "order:edit");
        Role normalUserRole = role(200L, "普通用户", DataScopeEnum.DEPT, null);

        when(roleMapper.findByUserId(10L)).thenReturn(Arrays.asList(readAllRole, deptEditRole));

        ActionDataScope listScope = service.resolveScope(operator, DataScopePermissions.USER_LIST);
        ActionDataScope editScope = service.resolveScope(operator, DataScopePermissions.USER_EDIT);
        ActionDataScope resetScope = service.resolveScope(operator, DataScopePermissions.USER_RESET_PWD);

        assertTrue(listScope.isAll());
        assertFalse(editScope.isAll());
        assertEquals(Collections.singleton(2L), editScope.getDeptIds());
        assertTrue(resetScope.isDenied());

        // 未来任意新业务权限码无需注册，直接按菜单归属的角色自动隔离范围
        assertTrue(service.resolveScope(operator, "order:list").isAll());
        assertEquals(Collections.singleton(2L), service.resolveScope(operator, "order:edit").getDeptIds());
        assertTrue(service.resolveScope(operator, "order:del").isDenied());

        // 同部门普通用户可编辑，且保持原部门
        User sameDeptTarget = user(20L, "alice", 2L, false);
        User updateSameDept = user(20L, "alice", 2L, false);
        assertDoesNotThrow(() -> service.checkUserUpdate(operator, sameDeptTarget,
                Collections.singletonList(normalUserRole), updateSameDept));

        // 调部门到无权部门被拒
        User moveOutRequest = user(20L, "alice", 5L, false);
        assertThrows(BadRequestException.class, () -> service.checkUserUpdate(operator, sameDeptTarget,
                Collections.singletonList(normalUserRole), moveOutRequest));

        // 外部门用户试图编辑或调入本部门被拒
        User otherDeptTarget = user(21L, "bob", 5L, false);
        User moveInRequest = user(21L, "bob", 2L, false);
        assertThrows(BadRequestException.class, () -> service.checkUserUpdate(operator, otherDeptTarget,
                Collections.singletonList(normalUserRole), moveInRequest));

        // 未单独授权重置密码被拒
        when(roleMapper.findByUserId(20L)).thenReturn(Collections.singletonList(normalUserRole));
        assertThrows(BadRequestException.class, () -> service.checkUserResetPwd(operator, Collections.singletonList(sameDeptTarget)));
    }

    @Test
    void returnsDeniedWhenNoMatchingPermissionOrValidScopeExists() {
        User operator = user(11L, "plain", 2L, false);
        Role noPermissionRole = role(103L, "无用户权限角色", DataScopeEnum.ALL, null, "dict:list");

        when(roleMapper.findByUserId(11L)).thenReturn(Collections.singletonList(noPermissionRole));

        ActionDataScope scope = service.resolveScope(operator, DataScopePermissions.USER_LIST);
        assertTrue(scope.isDenied());
        assertFalse(scope.isAll());
    }

    @Test
    void deptAndChildExpandsDescendantsWhileCustomUsesExactDeptIds() {
        User operator = user(12L, "lead", 7L, false);
        Role childRole = role(104L, "子树查看", DataScopeEnum.DEPT_AND_CHILD, null, DataScopePermissions.USER_LIST);
        Role customRole = role(105L, "精确自定义", DataScopeEnum.CUSTOM, null, DataScopePermissions.USER_EDIT);

        when(roleMapper.findByUserId(12L)).thenReturn(Arrays.asList(childRole, customRole));
        when(roleDeptMapper.findDeptIdsByRoleIds(Collections.singleton(105L))).thenReturn(Collections.singleton(7L));
        when(deptMapper.selectList(null)).thenReturn(Arrays.asList(
                dept(7L, null),
                dept(2L, 7L),
                dept(17L, 2L),
                dept(8L, null)
        ));

        ActionDataScope listScope = service.resolveScope(operator, DataScopePermissions.USER_LIST);
        ActionDataScope editScope = service.resolveScope(operator, DataScopePermissions.USER_EDIT);

        assertEquals(new LinkedHashSet<>(Arrays.asList(7L, 2L, 17L)), listScope.getDeptIds());
        assertEquals(Collections.singleton(7L), editScope.getDeptIds());
    }

    @Test
    void selfScopeMatchesOperatorUserIdAndBlocksDeptOrStatusSelfMutation() {
        User operator = user(30L, "selfUser", 2L, false);
        Role selfRole = role(106L, "仅本人", DataScopeEnum.SELF, null,
                DataScopePermissions.USER_LIST, DataScopePermissions.USER_EDIT);

        when(roleMapper.findByUserId(30L)).thenReturn(Collections.singletonList(selfRole));

        ActionDataScope listScope = service.resolveScope(operator, DataScopePermissions.USER_LIST);
        assertTrue(listScope.isSelf());
        assertEquals("selfUser", listScope.getOperatorUsername());
        assertTrue(listScope.allowsUserRecord(30L, 99L));
        assertFalse(listScope.allowsUserRecord(31L, 2L));

        User selfUpdateOk = user(30L, "selfUser", 2L, false);
        assertDoesNotThrow(() -> service.checkUserUpdate(operator, operator, Collections.singletonList(selfRole), selfUpdateOk));

        User selfDisable = user(30L, "selfUser", 2L, false);
        selfDisable.setEnabled(false);
        assertThrows(BadRequestException.class, () -> service.checkUserUpdate(operator, operator, Collections.singletonList(selfRole), selfDisable));

        User selfMoveDept = user(30L, "selfUser", 5L, false);
        assertThrows(BadRequestException.class, () -> service.checkUserUpdate(operator, operator, Collections.singletonList(selfRole), selfMoveDept));
    }

    @Test
    void createUserDecouplesAddFromAssignRoleAndEnforcesWhitelist() {
        User operator = user(40L, "hr", 2L, false);
        Role addOnlyRole = role(107L, "仅新增用户", DataScopeEnum.DEPT, null, DataScopePermissions.USER_ADD);
        Role employeeRole = role(201L, "普通员工", DataScopeEnum.DEPT, null);

        when(roleMapper.findByUserId(40L)).thenReturn(Collections.singletonList(addOnlyRole));
        when(roleMapper.selectBatchIds(Collections.singleton(201L))).thenReturn(Collections.singletonList(employeeRole));

        User noRoleNewUser = user(null, "newbie", 2L, false);
        assertDoesNotThrow(() -> service.checkUserCreate(operator, noRoleNewUser));

        User withRoleNewUser = user(null, "newbie2", 2L, false);
        withRoleNewUser.setRoles(Collections.singleton(employeeRole));
        assertThrows(BadRequestException.class, () -> service.checkUserCreate(operator, withRoleNewUser));
    }

    @Test
    void protectsHighPrivilegeSameDeptUsersFromTakeoverAndRestrictsRoleDefinitionsToAdmin() {
        User operator = user(50L, "deptAdmin", 2L, false);
        Role mgrRole = role(108L, "部门管理员", DataScopeEnum.DEPT, "201",
                DataScopePermissions.USER_EDIT,
                DataScopePermissions.USER_DEL,
                DataScopePermissions.USER_ASSIGN_ROLE,
                DataScopePermissions.USER_RESET_PWD);
        Role normalRole = role(201L, "普通员工", DataScopeEnum.DEPT, null);
        Role auditorRole = role(202L, "全公司审计", DataScopeEnum.ALL, null);

        when(roleMapper.findByUserId(50L)).thenReturn(Collections.singletonList(mgrRole));
        when(roleMapper.selectBatchIds(Collections.singleton(201L))).thenReturn(Collections.singletonList(normalRole));

        User auditor = user(60L, "auditor", 2L, false);
        when(roleMapper.findByUserId(60L)).thenReturn(Arrays.asList(normalRole, auditorRole));

        assertThrows(BadRequestException.class, () -> service.checkUserUpdate(operator, auditor,
                Arrays.asList(normalRole, auditorRole), user(60L, "auditor", 2L, false)));
        assertThrows(BadRequestException.class, () -> service.checkUserAssignRoles(operator, auditor,
                Arrays.asList(normalRole, auditorRole), Collections.singleton(201L)));
        assertThrows(BadRequestException.class, () -> service.checkUserDelete(operator, Collections.singletonList(auditor)));
        assertThrows(BadRequestException.class, () -> service.checkUserResetPwd(operator, Collections.singletonList(auditor)));

        assertThrows(BadRequestException.class, () -> service.requireAdmin(operator));
        assertDoesNotThrow(() -> service.requireAdmin(user(1L, "admin", 2L, true)));
    }

    @Test
    void preventsDisablingDemotingOrDeletingLastEnabledSuperAdmin() {
        User superAdmin = user(1L, "admin", 2L, true);
        Role superAdminRole = role(1L, "超级管理员", ElConstant.SUPER_ADMIN_ROLE, DataScopeEnum.ALL, null);
        Role normalRole = role(2L, "普通用户", "user", DataScopeEnum.DEPT, null);

        User disableReq = user(1L, "admin", 2L, true);
        disableReq.setEnabled(false);
        when(userMapper.countEnabledByRoleCode(ElConstant.SUPER_ADMIN_ROLE)).thenReturn(1);
        assertThrows(BadRequestException.class, () ->
                service.checkUserUpdate(superAdmin, superAdmin, Collections.singletonList(superAdminRole), disableReq));

        User anotherAdmin = user(9L, "admin2", 2L, true);
        when(roleMapper.selectBatchIds(Collections.singleton(2L))).thenReturn(Collections.singletonList(normalRole));
        assertThrows(BadRequestException.class, () ->
                service.checkUserAssignRoles(superAdmin, anotherAdmin,
                        Collections.singletonList(superAdminRole), Collections.singleton(2L)));

        when(roleMapper.findByUserId(9L)).thenReturn(Collections.singletonList(superAdminRole));
        assertThrows(BadRequestException.class, () ->
                service.checkUserDelete(superAdmin, Collections.singletonList(anotherAdmin)));
    }

    @Test
    void parsesAndJoinsCommaSeparatedAssignableRoleIdsCleanly() {
        assertEquals(new LinkedHashSet<>(Arrays.asList(2L, 5L, 9L)), Role.parseIdList(" 2, 5 ,9, "));
        assertTrue(Role.parseIdList(null).isEmpty());
        assertTrue(Role.parseIdList("   ").isEmpty());
        assertEquals("2,5,9", Role.joinIdList(Arrays.asList(9L, 2L, 5L, 2L, null)));
        assertNull(Role.joinIdList(Collections.emptySet()));
    }

    @Test
    void dataScopeOptionsReturnIndependentMaps() {
        List<Map<String, String>> options = DataScopePermissions.getDataScopeOptions();
        assertEquals(5, options.size());
        for (int i = 0; i < options.size(); i++) {
            for (int j = i + 1; j < options.size(); j++) {
                assertNotSame(options.get(i), options.get(j));
            }
        }
    }

    private User user(Long id, String username, Long deptId, boolean isAdmin) {
        User user = new User();
        user.setId(id);
        user.setUsername(username);
        user.setDeptId(deptId);
        if (deptId != null) {
            Dept dept = new Dept();
            dept.setId(deptId);
            user.setDept(dept);
        }
        user.setEnabled(true);
        if (isAdmin) {
            user.setRoles(Collections.singleton(role(1L, "超级管理员", ElConstant.SUPER_ADMIN_ROLE, DataScopeEnum.ALL, null)));
        }
        return user;
    }

    private Dept dept(Long id, Long pid) {
        Dept dept = new Dept();
        dept.setId(id);
        dept.setPid(pid);
        dept.setEnabled(true);
        return dept;
    }

    private Role role(Long id, String name, DataScopeEnum scopeEnum, String assignableRoleIdsRaw, String... permissions) {
        return role(id, name, "role_" + id, scopeEnum, assignableRoleIdsRaw, permissions);
    }

    private Role role(Long id, String name, String code, DataScopeEnum scopeEnum, String assignableRoleIdsRaw, String... permissions) {
        Role role = new Role();
        role.setId(id);
        role.setName(name);
        role.setCode(code);
        role.setDataScope(scopeEnum.getCode());
        role.setAssignableRoleIdsRaw(assignableRoleIdsRaw);
        Set<Menu> menus = new LinkedHashSet<>();
        long menuId = id * 100;
        for (String perm : permissions) {
            Menu menu = new Menu();
            menu.setId(menuId++);
            menu.setPermission(perm);
            menus.add(menu);
        }
        role.setMenus(menus);
        return role;
    }
}

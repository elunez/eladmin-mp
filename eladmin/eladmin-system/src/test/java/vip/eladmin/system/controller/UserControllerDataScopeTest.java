package vip.eladmin.system.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import vip.eladmin.system.model.entity.User;
import vip.eladmin.system.model.query.UserQueryCriteria;
import vip.eladmin.common.api.ConfigApi;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.system.service.AuthorizationService;
import vip.eladmin.system.service.DataScopePermissions;
import vip.eladmin.system.service.UserService;
import vip.eladmin.system.service.VerifyService;
import vip.eladmin.common.model.PageResult;
import vip.eladmin.common.utils.PageUtil;
import vip.eladmin.common.model.ActionDataScope;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 验证用户列表查询与导出共享同一操作级数据权限上下文与无权限短路
 */
class UserControllerDataScopeTest {

    private UserService userService;
    private AuthorizationService authorizationService;
    private UserController controller;
    private User operator;

    @BeforeEach
    void setUp() {
        userService = mock(UserService.class);
        authorizationService = mock(AuthorizationService.class);
        controller = new UserController(
                mock(PasswordEncoder.class),
                userService,
                authorizationService,
                mock(VerifyService.class),
                mock(ConfigApi.class)
        );
        operator = new User();
        operator.setId(10L);
        operator.setDeptId(2L);
        when(authorizationService.getCurrentOperator()).thenReturn(operator);
    }

    @Test
    void queryAndExportShortCircuitToEmptyWhenDenied() throws Exception {
        when(authorizationService.resolveScope(operator, DataScopePermissions.USER_LIST))
                .thenReturn(ActionDataScope.denied(DataScopePermissions.USER_LIST, 10L));

        ResponseEntity<PageResult<User>> response = controller.queryUser(new UserQueryCriteria());
        assertNotNull(response.getBody());
        assertEquals(0L, response.getBody().getTotalElements());
        assertTrue(response.getBody().getContent().isEmpty());

        HttpServletResponse httpResponse = mock(HttpServletResponse.class);
        controller.exportUser(httpResponse, new UserQueryCriteria());

        verify(userService, never()).queryAll(any(), any(Page.class));
        verify(userService, never()).queryAll(any());
        verify(userService).download(Collections.emptyList(), httpResponse);
    }

    @Test
    void queryAndExportKeepFilterDeptIdsSeparateFromDataScopeAndOverwriteForgedDeptIds() throws Exception {
        ActionDataScope deptScope = ActionDataScope.of(
                DataScopePermissions.USER_LIST, 10L, Collections.singleton(2L), false);
        when(authorizationService.resolveScope(operator, DataScopePermissions.USER_LIST)).thenReturn(deptScope);
        when(authorizationService.expandDeptAndChildren(7L))
                .thenReturn(new LinkedHashSet<>(Arrays.asList(7L, 2L, 5L)));
        when(userService.queryAll(any(UserQueryCriteria.class), any(Page.class)))
                .thenReturn(PageUtil.noData());
        when(userService.queryAll(any(UserQueryCriteria.class)))
                .thenReturn(Collections.emptyList());

        UserQueryCriteria queryCriteria = new UserQueryCriteria();
        queryCriteria.setDeptId(7L);
        queryCriteria.setDeptIds(Collections.singleton(999L)); // 模拟客户端伪造 deptIds
        controller.queryUser(queryCriteria);

        ArgumentCaptor<UserQueryCriteria> queryCaptor = ArgumentCaptor.forClass(UserQueryCriteria.class);
        verify(userService).queryAll(queryCaptor.capture(), any(Page.class));
        assertEquals(new LinkedHashSet<>(Arrays.asList(7L, 2L, 5L)), queryCaptor.getValue().getDeptIds());

        UserQueryCriteria exportCriteria = new UserQueryCriteria();
        exportCriteria.setDeptId(7L);
        HttpServletResponse httpResponse = mock(HttpServletResponse.class);
        controller.exportUser(httpResponse, exportCriteria);

        ArgumentCaptor<UserQueryCriteria> exportCaptor = ArgumentCaptor.forClass(UserQueryCriteria.class);
        verify(userService).queryAll(exportCaptor.capture());
        assertEquals(new LinkedHashSet<>(Arrays.asList(7L, 2L, 5L)), exportCaptor.getValue().getDeptIds());
        verify(userService).download(eq(Collections.emptyList()), eq(httpResponse));
    }

    @Test
    void queryPopulatesRowActionFlagsForReturnedUsers() {
        ActionDataScope allScope = ActionDataScope.all(DataScopePermissions.USER_LIST, 10L);
        when(authorizationService.resolveScope(operator, DataScopePermissions.USER_LIST)).thenReturn(allScope);
        List<User> rows = Collections.singletonList(new User());
        when(userService.queryAll(any(UserQueryCriteria.class), any(Page.class)))
                .thenReturn(PageUtil.toPage(rows, 1L));

        controller.queryUser(new UserQueryCriteria());
        verify(authorizationService).populateUserActionFlags(operator, rows);
    }

    @Test
    void createUserRejectsNonNullId() {
        User payload = new User();
        payload.setId(1L);
        payload.setUsername("pwned_admin");

        BadRequestException ex = assertThrows(BadRequestException.class, () -> controller.createUser(payload));
        assertTrue(ex.getMessage().contains("不能包含 ID"));
        verify(userService, never()).create(any(User.class));
    }
}

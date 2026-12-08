package vip.eladmin.common.config.mybatis;

import vip.eladmin.common.annotation.DataScope;
import vip.eladmin.common.model.ActionDataScope;
import vip.eladmin.common.model.DataScopeContextHolder;
import vip.eladmin.common.api.DataScopeProvider;
import org.apache.ibatis.builder.StaticSqlSource;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.SqlCommandType;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 验证 @DataScope 注解白名单前置拦截与 JSqlParser SQL 重写行为
 */
class AnnotationDataPermissionInterceptorTest {

    private static final String USER_FIND_ALL_SQL =
            "select u.*, j.job_id, r.role_id from (" +
            "select u.user_id, u.dept_id from sys_user u left join sys_dept d on u.dept_id = d.dept_id " +
            "where u.enabled = 1 order by u.user_id desc limit 0, 10" +
            ") u left join sys_users_jobs suj on u.user_id = suj.user_id";

    @Test
    void skipsNonAnnotatedMapperWithoutCallingProviderOrParsingSql() throws Exception {
        AtomicInteger providerCalls = new AtomicInteger();
        AnnotationDataPermissionInterceptor interceptor = newInterceptor(perm -> {
            providerCalls.incrementAndGet();
            return ActionDataScope.denied(perm, null);
        });

        // 故意传入非标准 SQL 片段：若未跳过 JSqlParser 会直接抛异常
        String rawSql = "NOT A VALID SQL FOR PARSER";
        BoundSql boundSql = runBeforeQuery(interceptor, SampleMapper.class.getName() + ".plainQuery", rawSql);

        assertEquals(0, providerCalls.get());
        assertEquals(rawSql, boundSql.getSql());
    }

    @Test
    void injectsDeptAndSelfIntoInnerSubqueryBeforeLimitForUserMapperStyle() throws Exception {
        AtomicReference<ActionDataScope> currentScope = new AtomicReference<>();
        AnnotationDataPermissionInterceptor interceptor = newInterceptor(perm -> currentScope.get());
        String msId = SampleMapper.class.getName() + ".findUsers";

        // 1) DEPT_AND_CHILD 部门集合注入到内层 sys_user u（在 LIMIT 之前）
        currentScope.set(ActionDataScope.of("user:list", 10L, "alice",
                new LinkedHashSet<>(Arrays.asList(2L, 17L)), false));
        String deptSql = runBeforeQuery(interceptor, msId, USER_FIND_ALL_SQL).getSql();
        assertTrue(deptSql.contains("u.dept_id IN (2, 17)"));
        assertTrue(deptSql.indexOf("u.dept_id IN (2, 17)") < deptSql.toLowerCase().indexOf("limit"));

        // 2) DEPT + SELF (USER_ID) 带括号组合
        currentScope.set(ActionDataScope.of("user:list", 10L, "alice",
                Collections.singleton(2L), true));
        String combinedSql = runBeforeQuery(interceptor, msId, USER_FIND_ALL_SQL).getSql();
        assertTrue(combinedSql.contains("(u.dept_id IN (2) OR u.user_id = 10)"));

        // 3) ALL 不追加条件
        currentScope.set(ActionDataScope.all("user:list", 1L, "admin"));
        String allSql = runBeforeQuery(interceptor, msId, USER_FIND_ALL_SQL).getSql();
        assertFalse(allSql.contains("1 = 0"));
        assertFalse(allSql.contains("u.dept_id IN"));

        // 4) DENIED 注入 1 = 0
        currentScope.set(ActionDataScope.denied("user:list", 10L, "alice"));
        String deniedSql = runBeforeQuery(interceptor, msId, USER_FIND_ALL_SQL).getSql();
        assertTrue(deniedSql.contains("1 = 0"));
        assertTrue(deniedSql.indexOf("1 = 0") < deniedSql.toLowerCase().indexOf("limit"));
    }

    @Test
    void supportsSingleTableBusinessMapperWithCreateByUsernameAndMpCountSuffix() throws Exception {
        ActionDataScope selfAndDept = ActionDataScope.of("order:list", 10L, "alice",
                Collections.singleton(3L), true);
        AnnotationDataPermissionInterceptor interceptor = newInterceptor(perm -> {
            assertEquals("order:list", perm);
            return selfAndDept;
        });

        String rawSql = "select * from biz_order where status = 1";
        String rewritten = runBeforeQuery(interceptor, SampleMapper.class.getName() + ".listOrders_mpCount", rawSql).getSql();
        assertTrue(rewritten.contains("(dept_id IN (3) OR create_by = 'alice')"));
    }

    @Test
    void respectsDataScopeContextHolderRunIgnore() throws Exception {
        AnnotationDataPermissionInterceptor interceptor = newInterceptor(perm -> ActionDataScope.denied(perm, 10L));
        String rawSql = "select * from biz_order where status = 1";

        BoundSql boundSql = DataScopeContextHolder.runIgnore(() -> {
            try {
                return runBeforeQuery(interceptor, SampleMapper.class.getName() + ".listOrders", rawSql);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        assertEquals(rawSql, boundSql.getSql());
    }

    private AnnotationDataPermissionInterceptor newInterceptor(DataScopeProvider provider) {
        DataScopeMetadataCache cache = new DataScopeMetadataCache();
        @SuppressWarnings("unchecked")
        ObjectProvider<DataScopeProvider> objectProvider = mock(ObjectProvider.class);
        when(objectProvider.getIfAvailable()).thenReturn(provider);
        ElDataPermissionHandler handler = new ElDataPermissionHandler(cache, objectProvider);
        return new AnnotationDataPermissionInterceptor(handler, cache);
    }

    private BoundSql runBeforeQuery(AnnotationDataPermissionInterceptor interceptor, String msId, String sql) throws Exception {
        Configuration configuration = new Configuration();
        MappedStatement ms = new MappedStatement.Builder(
                configuration,
                msId,
                new StaticSqlSource(configuration, sql),
                SqlCommandType.SELECT
        ).build();
        BoundSql boundSql = new BoundSql(configuration, sql, Collections.emptyList(), null);
        interceptor.beforeQuery(mock(Executor.class), ms, null, RowBounds.DEFAULT, mock(ResultHandler.class), boundSql);
        return boundSql;
    }

    interface SampleMapper {
        void plainQuery();

        @DataScope(
                permission = "user:list",
                tableName = "sys_user",
                deptAlias = "u",
                deptColumn = "dept_id",
                userAlias = "u",
                userColumn = "user_id",
                selfMatch = DataScope.SelfMatchType.USER_ID
        )
        void findUsers();

        @DataScope(permission = "order:list")
        void listOrders();
    }
}

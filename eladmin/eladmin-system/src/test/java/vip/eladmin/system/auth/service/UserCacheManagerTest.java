package vip.eladmin.system.auth.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vip.eladmin.common.config.RedisConfiguration;
import vip.eladmin.common.constant.CacheKey;
import vip.eladmin.common.utils.RedisUtils;
import vip.eladmin.system.auth.config.LoginProperties;
import vip.eladmin.system.model.entity.*;
import vip.eladmin.system.model.resp.AuthorityDto;
import vip.eladmin.system.model.resp.JwtUserDto;
import vip.eladmin.system.model.resp.OnlineSession;
import vip.eladmin.system.model.resp.OnlineUserDto;

import java.sql.Timestamp;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link UserCacheManager} 与 Jackson 3 Redis 序列化往返及事务同步单元测试
 */
@ExtendWith(MockitoExtension.class)
class UserCacheManagerTest {

    @Mock
    private RedisUtils redisUtils;

    @Test
    void jackson3RedisRoundTripPreservesJwtUserDtoAuthorizationRevision() {
        RedisSerializer<Object> serializer = RedisConfiguration.createJsonRedisSerializer();
        User user = new User();
        user.setId(7L);
        user.setUsername("alice");
        user.setPassword("encoded-password");
        user.setEnabled(true);

        JwtUserDto original = new JwtUserDto(user, Collections.singletonList(new AuthorityDto("user:list")));
        original.setAuthorizationRevision(3L);

        byte[] serialized = serializer.serialize(original);
        Object parsedObj = serializer.deserialize(serialized);
        assertInstanceOf(JwtUserDto.class, parsedObj);

        JwtUserDto parsed = (JwtUserDto) parsedObj;
        assertNotNull(parsed.getUser());
        assertEquals("alice", parsed.getUsername());
        assertEquals("encoded-password", parsed.getPassword());
        assertEquals(Collections.singleton("user:list"), parsed.getPermissions());
        assertEquals(3L, parsed.getAuthorizationRevision());
    }

    @Test
    void jackson3RedisRoundTripPreservesEntitiesWithTimestampsAndDates() {
        RedisSerializer<Object> serializer = RedisConfiguration.createJsonRedisSerializer();
        Timestamp now = Timestamp.valueOf("2026-12-21 09:30:00");
        Date loginDate = new Date(now.getTime());

        Dept dept = new Dept();
        dept.setId(2L);
        dept.setName("研发部");
        dept.setCreateTime(now);

        Role role = new Role();
        role.setId(1L);
        role.setName("超级管理员");
        role.setCode("super_admin");
        role.setCreateTime(now);

        Job job = new Job();
        job.setId(3L);
        job.setName("架构师");
        job.setCreateTime(now);

        User user = new User();
        user.setId(1L);
        user.setUsername("admin");
        user.setPassword("$2a$10$encoded");
        user.setEnabled(true);
        user.setDept(dept);
        user.setRoles(new LinkedHashSet<>(Collections.singleton(role)));
        user.setJobs(new LinkedHashSet<>(Collections.singleton(job)));
        user.setCreateTime(now);
        user.setUpdateTime(now);
        user.setPwdResetTime(loginDate);

        JwtUserDto jwtUser = new JwtUserDto(user, new ArrayList<>(Collections.singletonList(new AuthorityDto("ROLE_super_admin"))));
        jwtUser.setAuthorizationRevision(5L);
        JwtUserDto parsedJwt = (JwtUserDto) serializer.deserialize(serializer.serialize(jwtUser));
        assertNotNull(parsedJwt);
        assertEquals("$2a$10$encoded", parsedJwt.getPassword());
        assertEquals(now, parsedJwt.getUser().getCreateTime());
        assertEquals(loginDate, parsedJwt.getUser().getPwdResetTime());
        assertEquals("研发部", parsedJwt.getUser().getDept().getName());
        assertEquals(1, parsedJwt.getUser().getRoles().size());

        Menu menu = new Menu();
        menu.setId(10L);
        menu.setTitle("系统管理");
        menu.setIFrame(false);
        menu.setCreateTime(now);
        List<Menu> menus = new ArrayList<>(Collections.singletonList(menu));
        @SuppressWarnings("unchecked")
        List<Menu> parsedMenus = (List<Menu>) serializer.deserialize(serializer.serialize(menus));
        assertNotNull(parsedMenus);
        assertEquals(1, parsedMenus.size());
        assertEquals(Boolean.FALSE, parsedMenus.get(0).getIFrame());
        assertEquals(now, parsedMenus.get(0).getCreateTime());

        OnlineUserDto onlineUser = new OnlineUserDto("sid-1", "admin", "管理员", "研发部", "Chrome", "127.0.0.1", "内网IP", loginDate);
        OnlineSession session = new OnlineSession(onlineUser, "token-hash");
        OnlineSession parsedSession = (OnlineSession) serializer.deserialize(serializer.serialize(session));
        assertNotNull(parsedSession);
        assertEquals("token-hash", parsedSession.getTokenHash());
        assertEquals(loginDate, parsedSession.getUser().getLoginTime());
    }

    @Test
    void getUserCacheChecksAuthorizationRevisionAndReadsLongRevision() {
        UserCacheManager manager = new UserCacheManager();
        ReflectionTestUtils.setField(manager, "redisUtils", redisUtils);

        User user = new User();
        user.setId(5L);
        user.setUsername("bob");
        user.setPassword("encoded-password");
        JwtUserDto cached = new JwtUserDto(user, Collections.emptyList());
        cached.setAuthorizationRevision(2L);

        when(redisUtils.get(LoginProperties.cacheKey + "bob", JwtUserDto.class)).thenReturn(cached);
        when(redisUtils.get(CacheKey.ROLE_AUTH_REVISION + 5L, Long.class)).thenReturn(2L, 3L);

        assertSame(cached, manager.getUserCache("Bob"));
        assertNull(manager.getUserCache("Bob"));

        when(redisUtils.get(CacheKey.ROLE_AUTH_REVISION + 6L, Long.class)).thenReturn(null);
        assertEquals(0L, manager.authorizationRevision(6L));
    }

    @Test
    void addUserCacheUsesCanonicalUsernameAndNormalizesWhitespace() {
        UserCacheManager manager = new UserCacheManager();
        ReflectionTestUtils.setField(manager, "redisUtils", redisUtils);
        ReflectionTestUtils.setField(manager, "idleTime", 3600L);

        User user = new User();
        user.setId(1L);
        user.setUsername(" Admin ");
        user.setPassword("encoded-password");
        JwtUserDto dto = new JwtUserDto(user, Collections.emptyList());

        manager.addUserCache(dto);

        verify(redisUtils).set(eq(LoginProperties.cacheKey + "admin"), eq(dto), anyLong());
        verify(redisUtils, never()).set(eq(LoginProperties.cacheKey + "\u00e1dm\u00edn"), eq(dto), anyLong());

        manager.cleanUserCache(" Admin ");
        verify(redisUtils).del(LoginProperties.cacheKey + "admin");
    }

    @Test
    void getUserCacheRejectsStaleAliasEntryWithMismatchedCanonicalUsername() {
        UserCacheManager manager = new UserCacheManager();
        ReflectionTestUtils.setField(manager, "redisUtils", redisUtils);

        User user = new User();
        user.setId(1L);
        user.setUsername("admin");
        user.setPassword("encoded-password");
        JwtUserDto staleAliasEntry = new JwtUserDto(user, Collections.emptyList());
        staleAliasEntry.setAuthorizationRevision(0L);

        when(redisUtils.get(LoginProperties.cacheKey + "\u00e1dm\u00edn", JwtUserDto.class)).thenReturn(staleAliasEntry);

        assertNull(manager.getUserCache("\u00e1dm\u00edn"));
        verify(redisUtils, never()).get(eq(CacheKey.ROLE_AUTH_REVISION + 1L), eq(Long.class));
    }

    @Test
    void runAfterCommitExecutesOnlyOnCommitOrWithoutTransaction() {
        AtomicInteger counter = new AtomicInteger();
        UserCacheManager.runAfterCommit(counter::incrementAndGet);
        assertEquals(1, counter.get());

        TransactionSynchronizationManager.initSynchronization();
        try {
            UserCacheManager.runAfterCommit(counter::incrementAndGet);
            assertEquals(1, counter.get());
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK);
            }
            assertEquals(1, counter.get());
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
            assertEquals(2, counter.get());
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}

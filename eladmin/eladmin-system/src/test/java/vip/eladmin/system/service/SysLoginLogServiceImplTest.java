package vip.eladmin.system.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import net.dreamlu.mica.ip2region.core.Ip2regionSearcher;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.support.StaticApplicationContext;
import vip.eladmin.common.model.PageResult;
import vip.eladmin.common.utils.SpringBeanHolder;
import vip.eladmin.system.auth.service.LoginSecurityService;
import vip.eladmin.system.mapper.SysLoginLogMapper;
import vip.eladmin.system.model.entity.SysLoginLog;
import vip.eladmin.system.model.query.SysLoginLogQueryCriteria;
import vip.eladmin.system.service.impl.SysLoginLogServiceImpl;

import java.util.Arrays;
import java.util.Collections;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * {@link SysLoginLogServiceImpl} 持久化、锁定状态聚合、删除与解锁单元测试
 */
@ExtendWith(MockitoExtension.class)
class SysLoginLogServiceImplTest {

    private static StaticApplicationContext context;
    private static SpringBeanHolder holder;

    @Mock
    private SysLoginLogMapper sysLoginLogMapper;

    @Mock
    private LoginSecurityService loginSecurityService;

    private SysLoginLogServiceImpl service;

    @BeforeAll
    static void setUpContext() {
        context = new StaticApplicationContext();
        context.getBeanFactory().registerSingleton("ip2regionSearcher", mock(Ip2regionSearcher.class));
        holder = new SpringBeanHolder();
        holder.setApplicationContext(context);
    }

    @AfterAll
    static void tearDownContext() {
        holder.destroy();
        context.close();
    }

    @BeforeEach
    void setUp() {
        service = new SysLoginLogServiceImpl(sysLoginLogMapper, loginSecurityService);
    }

    @Test
    void saveRecordTruncatesOversizedFieldsAndFillsCreateTime() {
        SysLoginLog logRecord = new SysLoginLog();
        StringBuilder longMsg = new StringBuilder();
        for (int i = 0; i < 300; i++) {
            longMsg.append('a');
        }
        logRecord.setUsername("admin");
        logRecord.setMsg(longMsg.toString());
        logRecord.setRequestIp("127.0.0.1");

        service.saveRecord(logRecord);

        assertEquals(255, logRecord.getMsg().length());
        assertEquals(Boolean.FALSE, logRecord.getStatus());
        assertNotNull(logRecord.getCreateTime());
        verify(sysLoginLogMapper).insert(logRecord);
    }

    @Test
    void queryAllDeduplicatesUsernamesWhenEnrichingLockStatus() {
        SysLoginLog r1 = new SysLoginLog();
        r1.setId(1L);
        r1.setUsername("Alice");
        SysLoginLog r2 = new SysLoginLog();
        r2.setId(2L);
        r2.setUsername("alice");
        SysLoginLog r3 = new SysLoginLog();
        r3.setId(3L);
        r3.setUsername("");

        Page<SysLoginLog> page = new Page<>(1, 10);
        page.setRecords(Arrays.asList(r1, r2, r3));
        page.setTotal(3);
        SysLoginLogQueryCriteria criteria = new SysLoginLogQueryCriteria();

        when(sysLoginLogMapper.queryAll(criteria, page)).thenReturn(page);
        when(loginSecurityService.isLocked("Alice")).thenReturn(true);

        PageResult<SysLoginLog> result = service.queryAll(criteria, page);

        assertEquals(3L, result.getTotalElements());
        assertEquals(Boolean.TRUE, r1.getLocked());
        assertEquals(Boolean.TRUE, r2.getLocked());
        assertEquals(Boolean.FALSE, r3.getLocked());
        verify(loginSecurityService, times(1)).isLocked("Alice");
    }

    @Test
    void deleteClearAndUnlockDelegateCorrectly() {
        Set<Long> ids = Collections.singleton(10L);
        service.delete(ids);
        verify(sysLoginLogMapper).deleteBatchIds(ids);

        service.clearAll();
        verify(sysLoginLogMapper).deleteAll();

        service.unlockAccount("admin");
        verify(loginSecurityService).unlock("admin");
    }

    @Test
    void queryAllByUserReturnsPageWithoutLockStatusLookup() {
        SysLoginLog record = new SysLoginLog();
        record.setId(9L);
        record.setUsername("test");
        Page<SysLoginLog> page = new Page<>(1, 10);
        page.setRecords(Collections.singletonList(record));
        page.setTotal(1);
        SysLoginLogQueryCriteria criteria = new SysLoginLogQueryCriteria();
        criteria.setUsername("test");

        when(sysLoginLogMapper.queryAll(criteria, page)).thenReturn(page);

        PageResult<SysLoginLog> result = service.queryAllByUser(criteria, page);

        assertEquals(1L, result.getTotalElements());
        assertNull(record.getLocked());
        verifyNoInteractions(loginSecurityService);
    }
}

package vip.eladmin.system.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vip.eladmin.common.model.PageResult;
import vip.eladmin.common.utils.ExcelUtil;
import vip.eladmin.common.utils.PageUtil;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.system.auth.service.LoginSecurityService;
import vip.eladmin.system.mapper.SysLoginLogMapper;
import vip.eladmin.system.model.entity.SysLoginLog;
import vip.eladmin.system.model.query.SysLoginLogQueryCriteria;
import vip.eladmin.system.model.resp.SysLoginLogExportVo;
import vip.eladmin.system.service.SysLoginLogService;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 系统登录日志服务实现
 */
@Service
@RequiredArgsConstructor
public class SysLoginLogServiceImpl extends ServiceImpl<SysLoginLogMapper, SysLoginLog> implements SysLoginLogService {

    private final SysLoginLogMapper sysLoginLogMapper;
    private final LoginSecurityService loginSecurityService;

    @Override
    public PageResult<SysLoginLog> queryAll(SysLoginLogQueryCriteria criteria, Page<SysLoginLog> page) {
        IPage<SysLoginLog> result = sysLoginLogMapper.queryAll(criteria, page);
        if (result != null) {
            result = result.convert(this::toDemoLoginLog);
            enrichLockStatus(result.getRecords());
        }
        return PageUtil.toPage(result);
    }

    @Override
    public PageResult<SysLoginLog> queryAllByUser(SysLoginLogQueryCriteria criteria, Page<SysLoginLog> page) {
        IPage<SysLoginLog> result = sysLoginLogMapper.queryAll(criteria, page);
        return PageUtil.toPage(result == null ? null : result.convert(this::toDemoLoginLog));
    }

    private SysLoginLog toDemoLoginLog(SysLoginLog source) {
        SysLoginLog target = new SysLoginLog();
        BeanUtils.copyProperties(source, target, "requestIp");
        target.setRequestIp(StringUtils.maskIp(source.getRequestIp()));
        return target;
    }

    @Override
    public List<SysLoginLog> queryAll(SysLoginLogQueryCriteria criteria) {
        return sysLoginLogMapper.queryAll(criteria);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveRecord(SysLoginLog loginLog) {
        if (loginLog == null) {
            throw new IllegalArgumentException("LoginLog 不能为 null!");
        }
        loginLog.setUsername(truncate(loginLog.getUsername(), 100));
        loginLog.setMsg(truncate(loginLog.getMsg(), 255));
        loginLog.setRequestIp(truncate(loginLog.getRequestIp(), 64));
        loginLog.setBrowser(truncate(loginLog.getBrowser(), 100));
        loginLog.setOs(truncate(loginLog.getOs(), 100));
        if (loginLog.getStatus() == null) {
            loginLog.setStatus(Boolean.FALSE);
        }
        if (loginLog.getCreateTime() == null) {
            loginLog.setCreateTime(new Timestamp(System.currentTimeMillis()));
        }
        if (StringUtils.isNotBlank(loginLog.getRequestIp())) {
            loginLog.setAddress(truncate(StringUtils.getCityInfo(loginLog.getRequestIp()), 255));
        }
        sysLoginLogMapper.insert(loginLog);
    }

    @Override
    public void download(List<SysLoginLog> loginLogs, HttpServletResponse response) throws IOException {
        List<SysLoginLogExportVo> list = new ArrayList<>();
        if (loginLogs != null) {
            for (SysLoginLog item : loginLogs) {
                SysLoginLogExportVo vo = new SysLoginLogExportVo();
                vo.setUsername(item.getUsername());
                vo.setStatus(Boolean.TRUE.equals(item.getStatus()) ? "成功" : "失败");
                vo.setRequestIp(StringUtils.maskIp(item.getRequestIp()));
                vo.setAddress(item.getAddress());
                vo.setBrowser(item.getBrowser());
                vo.setOs(item.getOs());
                vo.setMsg(item.getMsg());
                vo.setCreateTime(item.getCreateTime());
                list.add(vo);
            }
        }
        ExcelUtil.exportExcel(list, SysLoginLogExportVo.class, response);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Set<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        sysLoginLogMapper.deleteBatchIds(ids);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void clearAll() {
        sysLoginLogMapper.deleteAll();
    }

    @Override
    public void unlockAccount(String username) {
        loginSecurityService.unlock(username);
    }

    private void enrichLockStatus(List<SysLoginLog> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        Map<String, Boolean> lockStateCache = new HashMap<>();
        for (SysLoginLog record : records) {
            if (record == null || StringUtils.isBlank(record.getUsername())) {
                if (record != null) {
                    record.setLocked(Boolean.FALSE);
                }
                continue;
            }
            String normalized = record.getUsername().trim().toLowerCase(Locale.ROOT);
            Boolean locked = lockStateCache.get(normalized);
            if (locked == null) {
                locked = loginSecurityService.isLocked(record.getUsername());
                lockStateCache.put(normalized, locked);
            }
            record.setLocked(locked);
        }
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}

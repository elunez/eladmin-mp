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

import cn.hutool.core.lang.Dict;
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
import vip.eladmin.system.mapper.SysLogMapper;
import vip.eladmin.system.model.entity.SysLog;
import vip.eladmin.system.model.query.SysLogQueryCriteria;
import vip.eladmin.system.model.resp.SysLogExportVo;
import vip.eladmin.system.service.SysLogService;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * @author Zheng Jie
 * @date 2018-11-24
 */
@Service
@RequiredArgsConstructor
public class SysLogServiceImpl extends ServiceImpl<SysLogMapper, SysLog> implements SysLogService {

    private final SysLogMapper sysLogMapper;

    @Override
    public PageResult<SysLog> queryAll(SysLogQueryCriteria criteria, Page<SysLog> page) {
        return PageUtil.toPage(sysLogMapper.queryAll(criteria, page).convert(this::toDemoLog));
    }

    @Override
    public List<SysLog> queryAll(SysLogQueryCriteria criteria) {
        return sysLogMapper.queryAll(criteria);
    }

    @Override
    public PageResult<SysLog> queryAllByUser(SysLogQueryCriteria criteria, Page<SysLog> page) {
        return PageUtil.toPage(sysLogMapper.queryAllByUser(criteria, page).convert(this::toDemoLog));
    }

    private SysLog toDemoLog(SysLog source) {
        SysLog result = new SysLog();
        // 原始参数和异常堆栈可能包含完整 IP。
        BeanUtils.copyProperties(source, result, "requestIp", "params", "exceptionDetail");
        result.setRequestIp(StringUtils.maskIp(source.getRequestIp()));
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveRecord(SysLog sysLog) {
        if (sysLog == null) {
            throw new IllegalArgumentException("Log 不能为 null!");
        }
        // 填充地理位置信息
        sysLog.setAddress(StringUtils.getCityInfo(sysLog.getRequestIp()));
        save(sysLog);
    }

    @Override
    public Object findByErrDetail(Long id) {
        return Dict.create().set("exception", "演示环境不公开异常堆栈");
    }

    @Override
    public void download(List<SysLog> sysLogs, HttpServletResponse response) throws IOException {
        List<SysLogExportVo> list = new ArrayList<>();
        for (SysLog sysLog : sysLogs) {
            SysLogExportVo vo = new SysLogExportVo();
            vo.setUsername(sysLog.getUsername());
            // 演示环境对 IP 脱敏且不导出异常堆栈
            vo.setRequestIp(StringUtils.maskIp(sysLog.getRequestIp()));
            vo.setAddress(sysLog.getAddress());
            vo.setDescription(sysLog.getDescription());
            vo.setBrowser(sysLog.getBrowser());
            vo.setTime(sysLog.getTime());
            vo.setCreateTime(sysLog.getCreateTime());
            list.add(vo);
        }
        ExcelUtil.exportExcel(list, SysLogExportVo.class, response);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delAllByError() {
        // 删除 ERROR 级别的日志
        sysLogMapper.deleteByLevel("ERROR");
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delAllByInfo() {
        // 删除 INFO 级别的日志
        sysLogMapper.deleteByLevel("INFO");
    }
}

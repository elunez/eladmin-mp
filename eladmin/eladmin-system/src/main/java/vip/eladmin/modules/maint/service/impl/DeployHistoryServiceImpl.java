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
package vip.eladmin.modules.maint.service.impl;

import cn.hutool.core.util.IdUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import vip.eladmin.modules.maint.domain.DeployHistory;
import vip.eladmin.modules.maint.domain.dto.DeployHistoryExportVo;
import vip.eladmin.modules.maint.domain.dto.DeployHistoryQueryCriteria;
import vip.eladmin.modules.maint.mapper.DeployHistoryMapper;
import vip.eladmin.modules.maint.service.DeployHistoryService;
import vip.eladmin.utils.DateUtil;
import vip.eladmin.utils.ExcelUtil;
import vip.eladmin.utils.PageResult;
import vip.eladmin.utils.PageUtil;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.*;

/**
* @author zhanghouying
* @date 2019-08-24
*/
@Service
@RequiredArgsConstructor
public class DeployHistoryServiceImpl extends ServiceImpl<DeployHistoryMapper, DeployHistory> implements DeployHistoryService {

    private final DeployHistoryMapper deployhistoryMapper;

    @Override
    public PageResult<DeployHistory> queryAll(DeployHistoryQueryCriteria criteria, Page<Object> page){
        return PageUtil.toPage(deployhistoryMapper.findAll(criteria, page));
    }

    @Override
    public List<DeployHistory> queryAll(DeployHistoryQueryCriteria criteria){
        return deployhistoryMapper.findAll(criteria);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void create(DeployHistory resources) {
        resources.setId(IdUtil.simpleUUID());
        if (resources.getDeployDate() == null) {
            resources.setDeployDate(DateUtil.getTimeStamp());
        }
        save(resources);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Set<String> ids) {
        removeBatchByIds(ids);
    }

    @Override
    public void download(List<DeployHistory> deployHistories, HttpServletResponse response) throws IOException {
        List<DeployHistoryExportVo> list = new ArrayList<>();
        for (DeployHistory deployHistory : deployHistories) {
            DeployHistoryExportVo vo = new DeployHistoryExportVo();
            vo.setDeployId(deployHistory.getDeployId());
            vo.setAppName(deployHistory.getAppName());
            vo.setIp(deployHistory.getIp());
            vo.setDeployDate(deployHistory.getDeployDate());
            vo.setDeployUser(deployHistory.getDeployUser());
            list.add(vo);
        }
        ExcelUtil.exportExcel(list, DeployHistoryExportVo.class, response);
    }
}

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

import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import vip.eladmin.config.AuthorityConfig;
import vip.eladmin.exception.BadRequestException;
import vip.eladmin.modules.maint.domain.App;
import vip.eladmin.modules.maint.domain.dto.AppExportVo;
import vip.eladmin.modules.maint.domain.dto.AppQueryCriteria;
import vip.eladmin.modules.maint.mapper.AppMapper;
import vip.eladmin.modules.maint.mapper.DeployMapper;
import vip.eladmin.modules.maint.mapper.DeployServerMapper;
import vip.eladmin.modules.maint.service.AppService;
import vip.eladmin.modules.maint.util.DeployFilePaths;
import vip.eladmin.utils.ExcelUtil;
import vip.eladmin.utils.PageResult;
import vip.eladmin.utils.PageUtil;
import org.springframework.http.HttpStatus;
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
public class AppServiceImpl extends ServiceImpl<AppMapper, App> implements AppService {

    private final AuthorityConfig authorityConfig;
    private final AppMapper appMapper;
    private final DeployMapper deployMapper;
    private final DeployServerMapper deployServerMapper;

    @Override
    public PageResult<App> queryAll(AppQueryCriteria criteria, Page<Object> page){
        return PageUtil.toPage(appMapper.queryAll(criteria, page));
    }

    @Override
    public List<App> queryAll(AppQueryCriteria criteria){
        return appMapper.queryAll(criteria);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void create(App resources) {
        checkScriptPermission(hasScript(resources.getStartScript()) || hasScript(resources.getDeployScript()));
        validatePaths(resources);
        resources.setId(null);
        save(resources);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(App resources) {
        if (resources.getId() == null) {
            throw new BadRequestException("请选择要修改的应用");
        }
        App app = lambdaQuery().eq(App::getId, resources.getId()).last("FOR UPDATE").one();
        if (app == null) {
            throw new BadRequestException("应用信息不存在");
        }
        checkScriptPermission(scriptChanged(resources.getStartScript(), app.getStartScript())
                || scriptChanged(resources.getDeployScript(), app.getDeployScript()));
        app.copy(resources);
        validatePaths(app);
        updateById(app);
    }

    private void checkScriptPermission(boolean scriptsChanged) {
        if (scriptsChanged && !authorityConfig.check("admin")) {
            throw new BadRequestException(HttpStatus.FORBIDDEN, "只有管理员可以新增或修改部署脚本和启动脚本");
        }
    }

    private boolean hasScript(String script) {
        return script != null && !script.trim().isEmpty();
    }

    private boolean scriptChanged(String submitted, String saved) {
        return submitted != null && !Objects.equals(submitted, saved);
    }

    private void validatePaths(App app) {
        DeployFilePaths.appName(app.getName());
        app.setUploadPath(DeployFilePaths.directory(app.getUploadPath()));
        app.setDeployPath(DeployFilePaths.directory(app.getDeployPath()));
        app.setBackupPath(DeployFilePaths.directory(app.getBackupPath()));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Set<Long> ids) {
        // 删除应用
        removeBatchByIds(ids);
        // 删除部署
        Set<Long> deployIds = deployMapper.getIdByAppIds(ids);
        if(CollUtil.isNotEmpty(deployIds)){
            deployServerMapper.deleteByDeployIds(deployIds);
            deployMapper.deleteBatchIds(deployIds);
        }
    }

    @Override
    public void download(List<App> apps, HttpServletResponse response) throws IOException {
        List<AppExportVo> list = new ArrayList<>();
        for (App app : apps) {
            AppExportVo vo = new AppExportVo();
            vo.setName(app.getName());
            vo.setPort(app.getPort());
            vo.setUploadPath(app.getUploadPath());
            vo.setDeployPath(app.getDeployPath());
            vo.setBackupPath(app.getBackupPath());
            vo.setStartScript(app.getStartScript());
            vo.setDeployScript(app.getDeployScript());
            vo.setCreateTime(app.getCreateTime());
            list.add(vo);
        }
        ExcelUtil.exportExcel(list, AppExportVo.class, response);
    }
}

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

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import vip.eladmin.exception.BadRequestException;
import vip.eladmin.modules.maint.domain.Server;
import vip.eladmin.modules.maint.domain.dto.ServerExportVo;
import vip.eladmin.modules.maint.domain.dto.ServerQueryCriteria;
import vip.eladmin.modules.maint.mapper.DeployServerMapper;
import vip.eladmin.modules.maint.mapper.ServerMapper;
import vip.eladmin.modules.maint.service.ServerService;
import vip.eladmin.modules.maint.util.ExecuteShellUtil;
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
public class ServerServiceImpl extends ServiceImpl<ServerMapper, Server> implements ServerService {

    private final ServerMapper serverMapper;
    private final DeployServerMapper deployServerMapper;

    @Override
    public PageResult<Server> queryAll(ServerQueryCriteria criteria, Page<Object> page){
        return PageUtil.toPage(serverMapper.findAll(criteria, page));
    }

    @Override
    public List<Server> queryAll(ServerQueryCriteria criteria){
        return serverMapper.findAll(criteria);
    }

    @Override
    public Server findByIp(String ip) {
        return serverMapper.findByIp(ip);
    }

    @Override
    public Boolean testConnect(Server resources) {
        Server connection = resources;
        if (resources.getId() != null && StrUtil.isEmpty(resources.getPassword())) {
            connection = getById(resources.getId());
            if (connection == null) {
                throw new BadRequestException("服务器配置不存在");
            }
            validateStoredConnection(connection, resources);
        }
        ExecuteShellUtil executeShellUtil = null;
        try {
            executeShellUtil = new ExecuteShellUtil(connection.getIp(), connection.getAccount(), connection.getPassword(), connection.getPort());
            return executeShellUtil.execute("ls")==0;
        } catch (Exception e) {
            return false;
        }finally {
            if (executeShellUtil != null) {
                executeShellUtil.close();
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void create(Server resources) {
        save(resources);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Server resources) {
        Server server = lambdaQuery().eq(Server::getId, resources.getId()).last("FOR UPDATE").one();
        if (server == null) {
            throw new BadRequestException("服务器配置不存在");
        }
        if (StrUtil.isEmpty(resources.getPassword())) {
            validateStoredConnection(server, resources);
            resources.setPassword(null);
        }
        server.copy(resources);
        updateById(server);
    }

    private void validateStoredConnection(Server saved, Server resources) {
        if ((resources.getIp() != null && !Objects.equals(resources.getIp(), saved.getIp()))
                || (resources.getPort() != null && !Objects.equals(resources.getPort(), saved.getPort()))
                || (resources.getAccount() != null && !Objects.equals(resources.getAccount(), saved.getAccount()))) {
            throw new BadRequestException("修改服务器地址、端口或账号时，请重新填写密码");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Set<Long> ids) {
        removeBatchByIds(ids);
        // 删除与之关联的服务
        deployServerMapper.deleteByServerIds(ids);
    }

    @Override
    public void download(List<Server> servers, HttpServletResponse response) throws IOException {
        List<ServerExportVo> list = new ArrayList<>();
        for (Server deploy : servers) {
            ServerExportVo vo = new ServerExportVo();
            vo.setName(deploy.getName());
            vo.setIp(deploy.getIp());
            vo.setPort(deploy.getPort());
            vo.setAccount(deploy.getAccount());
            vo.setCreateTime(deploy.getCreateTime());
            list.add(vo);
        }
        ExcelUtil.exportExcel(list, ServerExportVo.class, response);
    }
}

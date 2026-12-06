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
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import vip.eladmin.exception.BadRequestException;
import vip.eladmin.modules.maint.domain.Database;
import vip.eladmin.modules.maint.domain.dto.DatabaseExportVo;
import vip.eladmin.modules.maint.domain.dto.DatabaseQueryCriteria;
import vip.eladmin.modules.maint.mapper.DatabaseMapper;
import vip.eladmin.modules.maint.service.DatabaseService;
import vip.eladmin.modules.maint.util.SqlUtils;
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
public class DatabaseServiceImpl extends ServiceImpl<DatabaseMapper, Database> implements DatabaseService {

    private final DatabaseMapper databaseMapper;
    private final SqlUtils sqlUtils;

    @Override
    public PageResult<Database> queryAll(DatabaseQueryCriteria criteria, Page<Object> page){
        return PageUtil.toPage(databaseMapper.findAll(criteria, page).convert(database -> {
            Database result = new Database();
            result.copy(database);
            result.setJdbcUrl(sqlUtils.visibleJdbcUrl(database.getJdbcUrl()));
            return result;
        }));
    }

    @Override
    public List<Database> queryAll(DatabaseQueryCriteria criteria){
        return databaseMapper.findAll(criteria);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void create(Database resources) {
        sqlUtils.validateJdbcUrl(resources.getJdbcUrl());
        resources.setId(IdUtil.simpleUUID());
        save(resources);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Database resources) {
        Database database = lambdaQuery().eq(Database::getId, resources.getId()).last("FOR UPDATE").one();
        if (database == null) {
            throw new BadRequestException("数据库配置不存在");
        }
        if (StrUtil.isEmpty(resources.getPwd())) {
            validateStoredConnection(database, resources);
            resources.setPwd(null);
        }
        if (StrUtil.isEmpty(resources.getJdbcUrl())) {
            resources.setJdbcUrl(null);
        }
        database.copy(resources);
        sqlUtils.validateJdbcUrl(database.getJdbcUrl());
        updateById(database);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Set<String> ids) {
        removeBatchByIds(ids);
    }

    @Override
    public boolean testConnection(Database resources) {
        String jdbcUrl = resources.getJdbcUrl();
        String userName = resources.getUserName();
        String password = resources.getPwd();
        if (StrUtil.isNotEmpty(resources.getId()) && (StrUtil.isEmpty(jdbcUrl) || StrUtil.isEmpty(password))) {
            Database saved = getById(resources.getId());
            if (saved == null) {
                throw new BadRequestException("数据库配置不存在");
            }
            if (StrUtil.isEmpty(password)) {
                validateStoredConnection(saved, resources);
                password = saved.getPwd();
            }
            jdbcUrl = StrUtil.isEmpty(jdbcUrl) ? saved.getJdbcUrl() : jdbcUrl;
            userName = userName == null ? saved.getUserName() : userName;
        }
        return sqlUtils.testConnection(jdbcUrl, userName, password);
    }

    private void validateStoredConnection(Database saved, Database resources) {
        if ((StrUtil.isNotEmpty(resources.getJdbcUrl()) && !Objects.equals(resources.getJdbcUrl(), saved.getJdbcUrl()))
                || (resources.getUserName() != null && !Objects.equals(resources.getUserName(), saved.getUserName()))) {
            throw new BadRequestException("修改 JDBC 连接地址或用户名时，请重新填写数据库密码");
        }
    }

    @Override
    public void download(List<Database> databases, HttpServletResponse response) throws IOException {
        List<DatabaseExportVo> list = new ArrayList<>();
        for (Database database : databases) {
            DatabaseExportVo vo = new DatabaseExportVo();
            vo.setName(database.getName());
            vo.setJdbcUrl(sqlUtils.visibleJdbcUrl(database.getJdbcUrl()));
            vo.setUserName(database.getUserName());
            vo.setCreateTime(database.getCreateTime());
            list.add(vo);
        }
        ExcelUtil.exportExcel(list, DatabaseExportVo.class, response);
    }
}

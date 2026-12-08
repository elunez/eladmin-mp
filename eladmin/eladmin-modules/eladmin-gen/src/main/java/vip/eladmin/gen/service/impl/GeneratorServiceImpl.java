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
package vip.eladmin.gen.service.impl;

import cn.hutool.core.collection.CollectionUtil;
import cn.hutool.core.util.ZipUtil;
import cn.hutool.core.exceptions.UtilException;
import cn.hutool.extra.template.TemplateException;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import vip.eladmin.gen.model.entity.GenConfig;
import vip.eladmin.gen.model.entity.ColumnInfo;
import vip.eladmin.gen.model.dto.TableInfo;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.gen.mapper.ColumnInfoMapper;
import vip.eladmin.gen.service.GeneratorService;
import vip.eladmin.common.utils.FileUtil;
import vip.eladmin.gen.utils.GenUtil;
import vip.eladmin.common.model.PageResult;
import vip.eladmin.common.utils.PageUtil;
import vip.eladmin.common.utils.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * @author Zheng Jie
 * @date 2019-01-02
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GeneratorServiceImpl extends ServiceImpl<ColumnInfoMapper, ColumnInfo> implements GeneratorService {

    private final ColumnInfoMapper columnInfoMapper;

    @Value("${generator.backend-root:}")
    private String backendRoot;

    @Value("${generator.frontend-root:}")
    private String frontendRoot;

    @Override
    public PageResult<TableInfo> getTables(String name, Page<Object> page) {
        return PageUtil.toPage(columnInfoMapper.getTables(name, page));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<ColumnInfo> getColumns(String tableName) {
        List<ColumnInfo> columnInfos = columnInfoMapper.findByTableNameOrderByIdAsc(tableName);
        if (CollectionUtil.isNotEmpty(columnInfos)) {
            return columnInfos;
        } else {
            columnInfos = query(tableName);
            saveBatch(columnInfos);
            return columnInfos;
        }
    }

    private List<ColumnInfo> getColumnsForRender(String tableName) {
        List<ColumnInfo> columnInfos = columnInfoMapper.findByTableNameOrderByIdAsc(tableName);
        return CollectionUtil.isNotEmpty(columnInfos) ? columnInfos : query(tableName);
    }

    @Override
    public List<ColumnInfo> query(String tableName) {
        List<ColumnInfo> columnInfos = columnInfoMapper.getColumns(tableName);
        for (ColumnInfo columnInfo : columnInfos) {
            columnInfo.setTableName(tableName);
            if(GenUtil.PK.equalsIgnoreCase(columnInfo.getKeyType())
                    && GenUtil.EXTRA.equalsIgnoreCase(columnInfo.getExtra())){
                columnInfo.setNotNull(false);
            }
        }
        return columnInfos;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void sync(List<ColumnInfo> columnInfos, List<ColumnInfo> columnInfoList) {
        // 第一种情况，数据库类字段改变或者新增字段
        for (ColumnInfo columnInfo : columnInfoList) {
            // 根据字段名称查找
            List<ColumnInfo> columns = columnInfos.stream().filter(c -> c.getColumnName().equals(columnInfo.getColumnName())).collect(Collectors.toList());
            // 如果能找到，就修改部分可能被字段
            if (CollectionUtil.isNotEmpty(columns)) {
                ColumnInfo column = columns.get(0);
                column.setColumnType(columnInfo.getColumnType());
                column.setExtra(columnInfo.getExtra());
                column.setKeyType(columnInfo.getKeyType());
                if (StringUtils.isBlank(column.getRemark())) {
                    column.setRemark(columnInfo.getRemark());
                }
                saveOrUpdate(column);
            } else {
                // 如果找不到，则保存新字段信息
                save(columnInfo);
            }
        }
        // 第二种情况，数据库字段删除了
        for (ColumnInfo columnInfo : columnInfos) {
            // 根据字段名称查找
            List<ColumnInfo> columns = columnInfoList.stream().filter(c -> c.getColumnName().equals(columnInfo.getColumnName())).collect(Collectors.toList());
            // 如果找不到，就代表字段被删除了，则需要删除该字段
            if (CollectionUtil.isEmpty(columns)) {
                removeById(columnInfo);
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void save(List<ColumnInfo> columnInfos) {
        saveOrUpdateBatch(columnInfos);
    }

    @Override
    public void generator(GenConfig genConfig) {
        if (genConfig.getId() == null) {
            throw new BadRequestException("请先保存生成配置");
        }
        try {
            GenUtil.generatorCode(getColumnsForRender(genConfig.getTableName()), genConfig, backendRoot, frontendRoot);
        } catch (IOException | TemplateException e) {
            log.error(e.getMessage(), e);
            throw new BadRequestException("生成失败，请手动处理已生成的文件");
        }
    }

    @Override
    public ResponseEntity<Object> preview(GenConfig genConfig) {
        List<Map<String, Object>> genList = GenUtil.preview(getColumnsForRender(genConfig.getTableName()), genConfig);
        return new ResponseEntity<>(genList, HttpStatus.OK);
    }

    @Override
    public void download(GenConfig genConfig, HttpServletRequest request, HttpServletResponse response) {
        downloadArchive(Collections.singletonList(genConfig), false, request, response);
    }

    @Override
    public void downloadBatch(List<GenConfig> configs, HttpServletRequest request, HttpServletResponse response) {
        downloadArchive(configs, true, request, response);
    }

    private void downloadArchive(List<GenConfig> configs, boolean batch, HttpServletRequest request, HttpServletResponse response) {
        Path workspace = null;
        try {
            workspace = Files.createTempDirectory("eladmin-gen-");
            Path sources = Files.createDirectory(workspace.resolve("sources"));
            Map<String, Boolean> archivePaths = batch ? new HashMap<>() : null;
            for (GenConfig config : configs) {
                try {
                    GenUtil.download(getColumnsForRender(config.getTableName()), config, sources, archivePaths);
                } catch (BadRequestException e) {
                    if (!batch) {
                        throw e;
                    }
                    throw new BadRequestException("表 " + config.getTableName() + " 导出失败：" + e.getMessage());
                }
            }
            Path archive = workspace.resolve(batch ? "eladmin-batch.zip" : "eladmin.zip");
            ZipUtil.zip(sources.toString(), archive.toString(), false);
            FileUtil.downloadFile(request, response, archive.toFile(), false);
        } catch (IOException | TemplateException | UtilException e) {
            log.error("打包生成代码失败", e);
            throw new BadRequestException("打包失败");
        } finally {
            if (workspace != null) {
                try {
                    FileUtil.del(workspace.toFile());
                } catch (RuntimeException e) {
                    log.warn("清理代码生成临时目录失败", e);
                }
            }
        }
    }
}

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
import cn.hutool.core.exceptions.UtilException;
import cn.hutool.core.util.ZipUtil;
import cn.hutool.extra.template.TemplateException;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.spring.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.model.PageResult;
import vip.eladmin.common.utils.FileUtil;
import vip.eladmin.common.utils.PageUtil;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.gen.mapper.ColumnInfoMapper;
import vip.eladmin.gen.mapper.GenConfigMapper;
import vip.eladmin.gen.model.dto.PreviewFileDto;
import vip.eladmin.gen.model.dto.TableInfo;
import vip.eladmin.gen.model.entity.ColumnInfo;
import vip.eladmin.gen.model.entity.GenConfig;
import vip.eladmin.gen.service.GeneratorService;
import vip.eladmin.gen.utils.GenUtil;
import vip.eladmin.gen.utils.GeneratorPaths;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * @author Zheng Jie
 * @date 2019-01-02
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GeneratorServiceImpl extends ServiceImpl<ColumnInfoMapper, ColumnInfo> implements GeneratorService {

    private static final Set<String> AUDIT_COLUMNS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList("create_by", "update_by", "create_time", "update_time")));
    private static final Set<String> DATE_COLUMN_TYPES = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList("date", "datetime", "timestamp")));
    private static final Set<String> TEXTAREA_COLUMN_TYPES = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList("text", "mediumtext", "longtext", "json")));

    private final ColumnInfoMapper columnInfoMapper;
    private final GenConfigMapper genConfigMapper;

    @Value("${generator.backend-root:}")
    private String backendRoot;

    @Value("${generator.frontend-root:}")
    private String frontendRoot;

    @Override
    public PageResult<TableInfo> getTables(String name, Page<Object> page) {
        PageResult<TableInfo> result = PageUtil.toPage(columnInfoMapper.getTables(name, page));
        if (result != null && CollectionUtil.isNotEmpty(result.getContent())) {
            fillConfigFlags(result.getContent());
        }
        return result;
    }

    private void fillConfigFlags(List<TableInfo> tables) {
        List<String> tableNames = tables.stream()
                .map(TableInfo::getTableName)
                .filter(Objects::nonNull)
                .map(Object::toString)
                .distinct()
                .collect(Collectors.toList());
        if (tableNames.isEmpty()) {
            return;
        }
        List<GenConfig> configs = genConfigMapper.findByTableNames(tableNames);
        if (CollectionUtil.isEmpty(configs)) {
            return;
        }
        Map<String, GenConfig> configMap = configs.stream()
                .filter(c -> c.getTableName() != null)
                .collect(Collectors.toMap(GenConfig::getTableName, c -> c, (a, b) -> a));
        for (TableInfo table : tables) {
            if (table.getTableName() == null) {
                continue;
            }
            GenConfig config = configMap.get(table.getTableName().toString());
            if (config != null) {
                table.setConfigured(true);
                table.setCover(Boolean.TRUE.equals(config.getCover()));
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<ColumnInfo> getColumns(String tableName) {
        List<ColumnInfo> columnInfos = columnInfoMapper.findByTableNameOrderByIdAsc(tableName);
        if (CollectionUtil.isNotEmpty(columnInfos)) {
            return columnInfos;
        }
        columnInfos = query(tableName);
        if (CollectionUtil.isNotEmpty(columnInfos)) {
            saveBatch(columnInfos);
        }
        return columnInfos;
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
            applyColumnDefaults(columnInfo);
        }
        return columnInfos;
    }

    private void applyColumnDefaults(ColumnInfo columnInfo) {
        boolean isAutoPk = GenUtil.PK.equalsIgnoreCase(columnInfo.getKeyType())
                && GenUtil.EXTRA.equalsIgnoreCase(columnInfo.getExtra());
        if (isAutoPk) {
            columnInfo.setNotNull(false);
            columnInfo.setFormShow(false);
        } else if (columnInfo.getColumnName() != null
                && AUDIT_COLUMNS.contains(columnInfo.getColumnName().toLowerCase(Locale.ROOT))) {
            columnInfo.setFormShow(false);
        } else if (columnInfo.getFormShow() == null) {
            columnInfo.setFormShow(true);
        }
        if (columnInfo.getListShow() == null) {
            columnInfo.setListShow(true);
        }
        if (StringUtils.isBlank(columnInfo.getFormType())) {
            String columnType = columnInfo.getColumnType() == null
                    ? "" : columnInfo.getColumnType().toLowerCase(Locale.ROOT);
            if (DATE_COLUMN_TYPES.contains(columnType)) {
                columnInfo.setFormType("Date");
            } else if (TEXTAREA_COLUMN_TYPES.contains(columnType)) {
                columnInfo.setFormType("Textarea");
            } else {
                columnInfo.setFormType("Input");
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void sync(List<ColumnInfo> columnInfos, List<ColumnInfo> columnInfoList) {
        Map<String, ColumnInfo> existingMap = new LinkedHashMap<>();
        if (columnInfos != null) {
            for (ColumnInfo column : columnInfos) {
                existingMap.put(column.getColumnName(), column);
            }
        }
        Map<String, ColumnInfo> latestMap = new LinkedHashMap<>();
        List<ColumnInfo> toSave = new ArrayList<>();
        if (columnInfoList != null) {
            for (ColumnInfo latest : columnInfoList) {
                latestMap.put(latest.getColumnName(), latest);
                ColumnInfo existing = existingMap.get(latest.getColumnName());
                if (existing != null) {
                    existing.setColumnType(latest.getColumnType());
                    existing.setExtra(latest.getExtra());
                    existing.setKeyType(latest.getKeyType());
                    if (StringUtils.isBlank(existing.getRemark())) {
                        existing.setRemark(latest.getRemark());
                    }
                    toSave.add(existing);
                } else {
                    applyColumnDefaults(latest);
                    toSave.add(latest);
                }
            }
        }
        if (!toSave.isEmpty()) {
            saveOrUpdateBatch(toSave);
        }
        if (columnInfos != null && !columnInfos.isEmpty()) {
            List<Long> deleteIds = columnInfos.stream()
                    .filter(col -> !latestMap.containsKey(col.getColumnName()))
                    .map(ColumnInfo::getId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
            if (!deleteIds.isEmpty()) {
                removeByIds(deleteIds);
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void save(List<ColumnInfo> columnInfos) {
        if (CollectionUtil.isEmpty(columnInfos)) {
            throw new BadRequestException("字段配置不能为空");
        }
        String tableName = columnInfos.get(0).getTableName();
        GeneratorPaths.validateTableName(tableName);
        for (ColumnInfo columnInfo : columnInfos) {
            if (!tableName.equals(columnInfo.getTableName())) {
                throw new BadRequestException("每次只能保存同一张表的字段配置");
            }
        }
        List<ColumnInfo> existing = columnInfoMapper.findByTableNameOrderByIdAsc(tableName);
        Set<Long> existingIds = existing == null ? Collections.emptySet() : existing.stream()
                .map(ColumnInfo::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        for (ColumnInfo columnInfo : columnInfos) {
            if (columnInfo.getId() != null && !existingIds.contains(columnInfo.getId())) {
                throw new BadRequestException("包含无效的字段配置 ID");
            }
        }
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
    public List<PreviewFileDto> preview(GenConfig genConfig) {
        return GenUtil.preview(getColumnsForRender(genConfig.getTableName()), genConfig);
    }

    @Override
    public List<String> listModules() {
        return GeneratorPaths.listBackendModules(backendRoot);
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

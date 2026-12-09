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

import cn.hutool.core.collection.CollectionUtil;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.exception.EntityExistException;
import vip.eladmin.common.exception.EntityNotFoundException;
import vip.eladmin.system.model.entity.Dict;
import vip.eladmin.system.model.entity.DictDetail;
import vip.eladmin.system.mapper.DictDetailMapper;
import vip.eladmin.system.model.resp.DictExportVo;
import vip.eladmin.system.model.query.DictQueryCriteria;
import vip.eladmin.common.constant.CacheKey;
import vip.eladmin.common.utils.ExcelUtil;
import vip.eladmin.common.model.PageResult;
import vip.eladmin.common.utils.PageUtil;
import vip.eladmin.common.utils.RedisUtils;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.system.mapper.DictMapper;
import vip.eladmin.system.service.DictService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

/**
* @author Zheng Jie
* @date 2019-04-10
*/
@Service
@RequiredArgsConstructor
public class DictServiceImpl extends ServiceImpl<DictMapper, Dict> implements DictService {

    private final DictMapper dictMapper;
    private final RedisUtils redisUtils;
    private final DictDetailMapper dictDetailMapper;

    @Override
    public PageResult<Dict> queryAll(DictQueryCriteria criteria, Page<Object> page){
        IPage<Dict> dicts = dictMapper.findAll(criteria, page);
        attachDetailCounts(dicts.getRecords());
        return PageUtil.toPage(dicts);
    }

    @Override
    public List<Dict> queryAll(DictQueryCriteria criteria) {
        return dictMapper.findAll(criteria);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void create(Dict resources) {
        String name = normalizeName(resources.getName());
        if (lambdaQuery().eq(Dict::getName, name).one() != null) {
            throw new EntityExistException(Dict.class, "name", name);
        }
        resources.setName(name);
        save(resources);
        delCacheByName(name);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Dict resources) {
        Dict dict = getById(resources.getId());
        if (dict == null) {
            throw new EntityNotFoundException(Dict.class, "id", String.valueOf(resources.getId()));
        }
        String oldName = dict.getName();
        String newName = normalizeName(resources.getName());
        Dict existing = lambdaQuery().eq(Dict::getName, newName).one();
        if (existing != null && !existing.getId().equals(dict.getId())) {
            throw new EntityExistException(Dict.class, "name", newName);
        }
        dict.setName(newName);
        dict.setDescription(resources.getDescription());
        updateById(dict);
        // 清理旧、新字典编码缓存，防止改名后旧缓存残留
        delCacheByName(oldName);
        if (!Objects.equals(oldName, newName)) {
            delCacheByName(newName);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Set<Long> ids) {
        if (CollectionUtil.isEmpty(ids)) {
            return;
        }
        // 清理缓存
        List<Dict> dicts = dictMapper.selectBatchIds(ids);
        for (Dict dict : dicts) {
            delCaches(dict);
        }
        // 删除字典
        dictMapper.deleteBatchIds(ids);
        // 删除字典详情
        dictDetailMapper.deleteByDictBatchIds(ids);
    }

    @Override
    public void download(List<Dict> dicts, HttpServletResponse response) throws IOException {
        if (CollectionUtil.isNotEmpty(dicts) && dicts.stream().anyMatch(d -> d.getDictDetails() == null)) {
            attachDictDetails(dicts);
        }
        List<DictExportVo> list = new ArrayList<>();
        for (Dict dict : dicts) {
            List<DictDetail> dictDetails = dict.getDictDetails();
            if (CollectionUtil.isNotEmpty(dictDetails)) {
                for (DictDetail dictDetail : dictDetails) {
                    DictExportVo vo = new DictExportVo();
                    vo.setName(dict.getName());
                    vo.setDescription(dict.getDescription());
                    vo.setLabel(dictDetail.getLabel());
                    vo.setValue(dictDetail.getValue());
                    vo.setEnabled(Boolean.FALSE.equals(dictDetail.getEnabled()) ? "停用" : "启用");
                    vo.setCreateTime(dictDetail.getCreateTime());
                    list.add(vo);
                }
            } else {
                DictExportVo vo = new DictExportVo();
                vo.setName(dict.getName());
                vo.setDescription(dict.getDescription());
                vo.setCreateTime(dict.getCreateTime());
                list.add(vo);
            }
        }
        ExcelUtil.exportExcel(list, DictExportVo.class, response);
    }

    /**
     * 批量统计字典列表每行对应的字典项数量（列表不回传字典明细，点击抽屉再分页加载）
     */
    private void attachDetailCounts(List<Dict> dicts) {
        if (CollectionUtil.isEmpty(dicts)) {
            return;
        }
        Set<Long> dictIds = dicts.stream()
                .map(Dict::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, Integer> countMap = new HashMap<>();
        if (!dictIds.isEmpty()) {
            List<Map<String, Object>> rows = dictDetailMapper.countByDictIds(dictIds);
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    Long dictId = toLong(row.get("dictId"));
                    Integer count = toInt(row.get("detailCount"));
                    if (dictId != null && count != null) {
                        countMap.put(dictId, count);
                    }
                }
            }
        }
        for (Dict dict : dicts) {
            dict.setDictDetails(null);
            dict.setDetailCount(countMap.getOrDefault(dict.getId(), 0));
        }
    }

    private Long toLong(Object val) {
        if (val == null) {
            return null;
        }
        if (val instanceof Number) {
            return ((Number) val).longValue();
        }
        return Long.valueOf(val.toString());
    }

    private Integer toInt(Object val) {
        if (val == null) {
            return null;
        }
        if (val instanceof Number) {
            return ((Number) val).intValue();
        }
        return Integer.valueOf(val.toString());
    }

    private void attachDictDetails(List<Dict> dicts) {
        if (CollectionUtil.isEmpty(dicts)) {
            return;
        }
        Set<Long> dictIds = dicts.stream()
                .map(Dict::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (dictIds.isEmpty()) {
            dicts.forEach(d -> d.setDictDetails(Collections.emptyList()));
            return;
        }
        List<DictDetail> details = dictDetailMapper.findByDictIds(dictIds);
        Map<Long, List<DictDetail>> grouped = details.stream()
                .filter(item -> item.getDictId() != null)
                .collect(Collectors.groupingBy(DictDetail::getDictId));
        for (Dict dict : dicts) {
            dict.setDictDetails(grouped.getOrDefault(dict.getId(), Collections.emptyList()));
        }
    }

    private String normalizeName(String name) {
        if (StringUtils.isBlank(name)) {
            throw new BadRequestException("字典编码不能为空");
        }
        return name.trim();
    }

    public void delCaches(Dict dict){
        if (dict != null) {
            delCacheByName(dict.getName());
        }
    }

    private void delCacheByName(String name) {
        if (StringUtils.isNotBlank(name)) {
            redisUtils.del(CacheKey.DICT_NAME + name);
        }
    }
}

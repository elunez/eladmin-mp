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
package vip.eladmin.modules.system.service.impl;

import cn.hutool.core.collection.CollectionUtil;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import vip.eladmin.exception.BadRequestException;
import vip.eladmin.exception.EntityExistException;
import vip.eladmin.exception.EntityNotFoundException;
import vip.eladmin.modules.system.domain.Dict;
import vip.eladmin.modules.system.domain.DictDetail;
import vip.eladmin.modules.system.mapper.DictDetailMapper;
import vip.eladmin.modules.system.domain.dto.DictQueryCriteria;
import vip.eladmin.utils.*;
import vip.eladmin.modules.system.mapper.DictMapper;
import vip.eladmin.modules.system.service.DictService;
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
        attachDictDetails(dicts.getRecords());
        return PageUtil.toPage(dicts);
    }

    @Override
    public List<Dict> queryAll(DictQueryCriteria criteria) {
        List<Dict> dicts = dictMapper.findAll(criteria);
        attachDictDetails(dicts);
        return dicts;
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
        List<Map<String, Object>> list = new ArrayList<>();
        for (Dict dict : dicts) {
            List<DictDetail> dictDetails = dict.getDictDetails();
            if(CollectionUtil.isNotEmpty(dictDetails)){
                for (DictDetail dictDetail : dictDetails) {
                    Map<String,Object> map = new LinkedHashMap<>();
                    map.put("字典编码", dict.getName());
                    map.put("字典名称", dict.getDescription());
                    map.put("字典标签", dictDetail.getLabel());
                    map.put("字典值", dictDetail.getValue());
                    map.put("状态", Boolean.FALSE.equals(dictDetail.getEnabled()) ? "停用" : "启用");
                    map.put("创建日期", dictDetail.getCreateTime());
                    list.add(map);
                }
            } else {
                Map<String,Object> map = new LinkedHashMap<>();
                map.put("字典编码", dict.getName());
                map.put("字典名称", dict.getDescription());
                map.put("字典标签", null);
                map.put("字典值", null);
                map.put("状态", null);
                map.put("创建日期", dict.getCreateTime());
                list.add(map);
            }
        }
        FileUtil.downloadExcel(list, response);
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
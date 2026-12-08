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

import cn.hutool.core.collection.CollUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.exception.EntityExistException;
import vip.eladmin.common.exception.EntityNotFoundException;
import vip.eladmin.system.model.entity.Dict;
import vip.eladmin.system.model.entity.DictDetail;
import vip.eladmin.system.mapper.DictMapper;
import vip.eladmin.system.model.query.DictDetailQueryCriteria;
import vip.eladmin.common.constant.CacheKey;
import vip.eladmin.common.model.PageResult;
import vip.eladmin.common.utils.PageUtil;
import vip.eladmin.common.utils.RedisUtils;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.system.mapper.DictDetailMapper;
import vip.eladmin.system.service.DictDetailService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

/**
* @author Zheng Jie
* @date 2019-04-10
*/
@Service
@RequiredArgsConstructor
public class DictDetailServiceImpl extends ServiceImpl<DictDetailMapper, DictDetail> implements DictDetailService {

    private static final Set<String> ALLOWED_TAG_TYPES = new HashSet<>(
            Arrays.asList("primary", "success", "warning", "danger", "info"));

    private final DictMapper dictMapper;
    private final DictDetailMapper dictDetailMapper;
    private final RedisUtils redisUtils;

    @Override
    public PageResult<DictDetail> queryAll(DictDetailQueryCriteria criteria, Page<Object> page) {
        return PageUtil.toPage(dictDetailMapper.findAll(criteria, page));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void create(DictDetail resources) {
        Long dictId = (resources.getDict() != null && resources.getDict().getId() != null)
                ? resources.getDict().getId()
                : resources.getDictId();
        if (dictId == null) {
            throw new BadRequestException("所属字典不能为空");
        }
        Dict dict = dictMapper.selectById(dictId);
        if (dict == null) {
            throw new EntityNotFoundException(Dict.class, "id", String.valueOf(dictId));
        }

        String label = normalizeRequired(resources.getLabel(), "字典标签不能为空");
        String value = normalizeRequired(resources.getValue(), "字典值不能为空");
        DictDetail existing = lambdaQuery()
                .eq(DictDetail::getDictId, dictId)
                .eq(DictDetail::getValue, value)
                .one();
        if (existing != null) {
            throw new EntityExistException(DictDetail.class, "value", value);
        }

        resources.setDictId(dictId);
        resources.setLabel(label);
        resources.setValue(value);
        resources.setTagType(normalizeTagType(resources.getTagType()));
        if (resources.getDictSort() == null) {
            resources.setDictSort(999);
        }
        if (resources.getEnabled() == null) {
            resources.setEnabled(Boolean.TRUE);
        }
        save(resources);
        // 清理缓存
        delCacheByDictName(dict.getName());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(DictDetail resources) {
        DictDetail dictDetail = getById(resources.getId());
        if (dictDetail == null) {
            throw new EntityNotFoundException(DictDetail.class, "id", String.valueOf(resources.getId()));
        }

        String label = normalizeRequired(resources.getLabel(), "字典标签不能为空");
        String value = normalizeRequired(resources.getValue(), "字典值不能为空");
        DictDetail existing = lambdaQuery()
                .eq(DictDetail::getDictId, dictDetail.getDictId())
                .eq(DictDetail::getValue, value)
                .one();
        if (existing != null && !existing.getId().equals(dictDetail.getId())) {
            throw new EntityExistException(DictDetail.class, "value", value);
        }

        dictDetail.setLabel(label);
        dictDetail.setValue(value);
        dictDetail.setTagType(normalizeTagType(resources.getTagType()));
        if (resources.getDictSort() != null) {
            dictDetail.setDictSort(resources.getDictSort());
        }
        if (resources.getEnabled() != null) {
            dictDetail.setEnabled(resources.getEnabled());
        }
        updateById(dictDetail);
        // 清理缓存
        delCaches(dictDetail);
    }

    @Override
    public List<DictDetail> getDictByName(String name) {
        String key = CacheKey.DICT_NAME + name;
        List<DictDetail> dictDetails = redisUtils.getList(key, DictDetail.class);
        if(CollUtil.isEmpty(dictDetails)){
            dictDetails = dictDetailMapper.findByDictName(name);
            redisUtils.set(key, dictDetails, 1 , TimeUnit.DAYS);
        }
        return dictDetails;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        DictDetail dictDetail = getById(id);
        if (dictDetail == null) {
            return;
        }
        removeById(id);
        // 清理缓存
        delCaches(dictDetail);
    }

    private String normalizeRequired(String text, String message) {
        if (StringUtils.isBlank(text)) {
            throw new BadRequestException(message);
        }
        return text.trim();
    }

    private String normalizeTagType(String tagType) {
        if (StringUtils.isBlank(tagType)) {
            return null;
        }
        String normalized = tagType.trim().toLowerCase();
        if (!ALLOWED_TAG_TYPES.contains(normalized)) {
            throw new BadRequestException("不支持的标签样式：" + tagType);
        }
        return normalized;
    }

    public void delCaches(DictDetail dictDetail){
        if (dictDetail == null) {
            return;
        }
        Long dictId = dictDetail.getDictId() != null
                ? dictDetail.getDictId()
                : (dictDetail.getDict() != null ? dictDetail.getDict().getId() : null);
        if (dictId == null) {
            return;
        }
        Dict dict = dictMapper.selectById(dictId);
        if (dict != null) {
            delCacheByDictName(dict.getName());
        }
    }

    private void delCacheByDictName(String dictName) {
        if (StringUtils.isNotBlank(dictName)) {
            redisUtils.del(CacheKey.DICT_NAME + dictName);
        }
    }
}

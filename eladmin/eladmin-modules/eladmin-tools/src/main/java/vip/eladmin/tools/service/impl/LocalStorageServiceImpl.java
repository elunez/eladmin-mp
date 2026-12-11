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
package vip.eladmin.tools.service.impl;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import vip.eladmin.common.api.ConfigApi;
import vip.eladmin.common.config.properties.FileProperties;
import vip.eladmin.common.constant.SysConfigKeys;
import vip.eladmin.tools.model.entity.LocalStorage;
import vip.eladmin.tools.model.resp.LocalStorageExportVo;
import vip.eladmin.tools.model.query.LocalStorageQueryCriteria;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.tools.mapper.LocalStorageMapper;
import vip.eladmin.common.utils.ExcelUtil;
import vip.eladmin.common.utils.FileUtil;
import vip.eladmin.common.model.PageResult;
import vip.eladmin.common.utils.PageUtil;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.tools.service.LocalStorageService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.web.multipart.MultipartFile;
import javax.servlet.http.HttpServletResponse;

/**
* @author Zheng Jie
* @date 2019-09-05
*/
@Service
@RequiredArgsConstructor
public class LocalStorageServiceImpl extends ServiceImpl<LocalStorageMapper, LocalStorage> implements LocalStorageService {

    private final LocalStorageMapper localStorageMapper;
    private final FileProperties properties;
    private final ConfigApi configApi;

    @Override
    public PageResult<LocalStorage> queryAll(LocalStorageQueryCriteria criteria, Page<Object> page){
        return PageUtil.toPage(localStorageMapper.findAll(criteria, page));
    }

    @Override
    public List<LocalStorage> queryAll(LocalStorageQueryCriteria criteria){
        return localStorageMapper.findAll(criteria);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public LocalStorage create(String name, MultipartFile multipartFile) {
        long fallbackMaxSize = properties.getMaxSize() != null && properties.getMaxSize() > 0 ? properties.getMaxSize() : 100L;
        int configuredMaxSize = configApi.getInt(SysConfigKeys.FILE_MAX_SIZE, (int) fallbackMaxSize);
        long maxSize = configuredMaxSize > 0 ? configuredMaxSize : fallbackMaxSize;
        FileUtil.checkSize(maxSize, multipartFile.getSize());
        String suffix = FileUtil.getUploadExtension(multipartFile.getOriginalFilename());
        String type = FileUtil.getFileType(suffix);
        File file = FileUtil.upload(multipartFile, properties.getPath().getPath(), type);
        try {
            name = StringUtils.isBlank(name) ? FileUtil.getFileNameNoEx(multipartFile.getOriginalFilename()) : name;
            LocalStorage localStorage = new LocalStorage(
                    file.getName(),
                    name,
                    suffix,
                    file.getPath(),
                    type,
                    FileUtil.getSize(multipartFile.getSize())
            );
            save(localStorage);
            return localStorage;
        }catch (Exception e){
            FileUtil.del(file);
            throw e;
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(LocalStorage resources) {
        LocalStorage localStorage = getById(resources.getId());
        if (localStorage == null) {
            throw new BadRequestException("文件记录不存在");
        }
        localStorage.copy(resources);
        saveOrUpdate(localStorage);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteAll(Long[] ids) {
        for (Long id : ids) {
            LocalStorage storage = getById(id);
            if (storage == null) {
                continue;
            }
            removeById(storage);
            FileUtil.del(storage.getPath());
        }
    }

    @Override
    public void download(List<LocalStorage> queryAll, HttpServletResponse response) throws IOException {
        List<LocalStorageExportVo> list = new ArrayList<>();
        for (LocalStorage localStorage : queryAll) {
            LocalStorageExportVo vo = new LocalStorageExportVo();
            vo.setRealName(localStorage.getRealName());
            vo.setName(localStorage.getName());
            vo.setType(localStorage.getType());
            vo.setSize(localStorage.getSize());
            vo.setCreateBy(localStorage.getCreateBy());
            vo.setCreateTime(localStorage.getCreateTime());
            list.add(vo);
        }
        ExcelUtil.exportExcel(list, LocalStorageExportVo.class, response);
    }
}

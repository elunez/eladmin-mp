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

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.exception.EntityExistException;
import vip.eladmin.system.model.entity.Job;
import vip.eladmin.system.mapper.UserMapper;
import vip.eladmin.system.model.resp.JobExportVo;
import vip.eladmin.system.model.query.JobQueryCriteria;
import vip.eladmin.common.constant.CacheKey;
import vip.eladmin.common.utils.ExcelUtil;
import vip.eladmin.common.model.PageResult;
import vip.eladmin.common.utils.PageUtil;
import vip.eladmin.common.utils.RedisUtils;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.system.mapper.JobMapper;
import vip.eladmin.system.service.JobService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.TimeUnit;

/**
* @author Zheng Jie
* @date 2019-03-29
*/
@Service
@RequiredArgsConstructor
public class JobServiceImpl extends ServiceImpl<JobMapper, Job> implements JobService {

    private final JobMapper jobMapper;
    private final RedisUtils redisUtils;
    private final UserMapper userMapper;

    @Override
    public PageResult<Job> queryAll(JobQueryCriteria criteria, Page<Object> page) {
        return PageUtil.toPage(jobMapper.findAll(criteria, page));
    }

    @Override
    public List<Job> queryAll(JobQueryCriteria criteria) {
        return jobMapper.findAll(criteria);
    }

    @Override
    public Job findById(Long id) {
        String key = CacheKey.JOB_ID + id;
        Job job = redisUtils.get(key, Job.class);
        if(job == null){
            job = getById(id);
            redisUtils.set(key, job, 1, TimeUnit.DAYS);
        }
        return job;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void create(Job resources) {
        Job job = jobMapper.findByName(resources.getName());
        if(job != null){
            throw new EntityExistException("岗位名称 [" + resources.getName() + "] 已存在");
        }
        checkJobCode(resources);
        if ("".equals(resources.getJobCode())) {
            resources.setJobCode(null);
        }
        try {
            save(resources);
        } catch (DuplicateKeyException e) {
            throw new BadRequestException("岗位名称或编码已存在");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Job resources) {
        Job job = getById(resources.getId());
        Job old = jobMapper.findByName(resources.getName());
        if(old != null && !old.getId().equals(resources.getId())){
            throw new EntityExistException("岗位名称 [" + resources.getName() + "] 已存在");
        }
        if (job == null) {
            throw new BadRequestException("岗位不存在");
        }
        checkJobCode(resources);
        try {
            if ("".equals(resources.getJobCode())) {
                // 显式清空编码。旧客户端省略该字段时保留原值。
                resources.setJobCode(null);
                jobMapper.update(resources, Wrappers.lambdaUpdate(Job.class)
                        .eq(Job::getId, resources.getId()).set(Job::getJobCode, null));
            } else {
                updateById(resources);
            }
        } catch (DuplicateKeyException e) {
            throw new BadRequestException("岗位名称或编码已存在");
        }
        // 删除缓存
        delCaches(resources.getId());
    }

    private void checkJobCode(Job resources) {
        if (StringUtils.isEmpty(resources.getJobCode())) {
            return;
        }
        Job existing = jobMapper.findByJobCode(resources.getJobCode());
        if (existing != null && !existing.getId().equals(resources.getId())) {
            throw new BadRequestException("岗位编码已存在");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Set<Long> ids) {
        removeBatchByIds(ids);
        // 删除缓存
        ids.forEach(this::delCaches);
    }

    @Override
    public void download(List<Job> jobs, HttpServletResponse response) throws IOException {
        List<JobExportVo> list = new ArrayList<>();
        for (Job job : jobs) {
            JobExportVo vo = new JobExportVo();
            vo.setName(job.getName());
            vo.setJobCode(job.getJobCode());
            vo.setEnabled(Boolean.TRUE.equals(job.getEnabled()) ? "启用" : "停用");
            vo.setCreateTime(job.getCreateTime());
            list.add(vo);
        }
        ExcelUtil.exportExcel(list, JobExportVo.class, response);
    }

    @Override
    public void verification(Set<Long> ids) {
        if(userMapper.countByJobs(ids) > 0){
            throw new BadRequestException("所选的岗位中存在用户关联，请解除关联再试！");
        }
    }

    public void delCaches(Long id){
        redisUtils.del(CacheKey.JOB_ID + id);
    }
}

/*
 *  Copyright 2019-2026 Zheng Jie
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
package vip.eladmin.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import vip.eladmin.system.model.entity.SysConfig;
import vip.eladmin.system.model.query.SysConfigQueryCriteria;
import java.util.List;

/**
 * 系统参数配置 Mapper
 *
 * @author Zheng Jie
 * @date 2026-12-11
 */
@Mapper
public interface SysConfigMapper extends BaseMapper<SysConfig> {

    /**
     * 分页条件查询参数配置
     *
     * @param criteria 查询条件
     * @param page 分页参数
     * @return 参数配置分页结果
     */
    IPage<SysConfig> findAll(@Param("criteria") SysConfigQueryCriteria criteria, Page<Object> page);

    /**
     * 查询全部匹配的参数配置
     *
     * @param criteria 查询条件
     * @return 参数配置列表
     */
    List<SysConfig> findAll(@Param("criteria") SysConfigQueryCriteria criteria);

    /**
     * 按参数键名查询唯一记录
     *
     * @param configKey 参数键名
     * @return 参数配置实体
     */
    @Select("SELECT config_id AS id, name, config_key, config_value, built_in, config_sort, remark, " +
            "create_by, update_by, create_time, update_time FROM sys_config WHERE config_key = #{configKey}")
    SysConfig findByConfigKey(@Param("configKey") String configKey);
}

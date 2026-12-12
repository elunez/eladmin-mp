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
package vip.eladmin.tools.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import vip.eladmin.tools.model.entity.AlipayConfig;

/**
 * @author Zheng Jie
 * @description
 * @date 2023-06-14
 **/
@Mapper
public interface AliPayConfigMapper extends BaseMapper<AlipayConfig> {

    /**
     * 按主键加排他锁查询支付宝配置
     *
     * @param id 配置主键
     * @return 支付宝配置实体
     */
    @Select("SELECT config_id AS id, app_id, charset, format, gateway_url, notify_url, private_key, public_key, return_url, sign_type, sys_service_provider_id FROM tool_alipay_config WHERE config_id = #{id} FOR UPDATE")
    AlipayConfig selectByIdForUpdate(@Param("id") Long id);
}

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
package vip.eladmin.config.mybatis;

import cn.hutool.core.date.DateTime;
import com.baomidou.mybatisplus.core.handlers.MetaObjectHandler;
import vip.eladmin.utils.SecurityUtils;
import org.apache.ibatis.reflection.MetaObject;
import org.springframework.stereotype.Component;
import java.sql.Timestamp;

/**
 * @author Zheng Jie
 * @description
 * @date 2023-06-13
 **/
/**
 * MyBatis-Plus 公共审计字段自动填充处理器（负责插入与更新时的操作人与时间）
 *
 * @author Zheng Jie
 * @date 2023-06-12
 */
@Component
public class MyMetaObjectHandler implements MetaObjectHandler {

    @Override
    public void insertFill(MetaObject metaObject) {
        Timestamp now = DateTime.now().toTimestamp();
        String username = resolveCurrentUsername();
        this.strictInsertFill(metaObject, "createTime", Timestamp.class, now);
        this.strictInsertFill(metaObject, "updateTime", Timestamp.class, now);
        this.strictInsertFill(metaObject, "createBy", String.class, username);
        this.strictInsertFill(metaObject, "updateBy", String.class, username);
    }

    @Override
    public void updateFill(MetaObject metaObject) {
        // 使用 setFieldValByName 强制覆盖，避免先查后改时原值非空导致 strictUpdateFill 静默跳过
        this.setFieldValByName("updateTime", DateTime.now().toTimestamp(), metaObject);
        this.setFieldValByName("updateBy", resolveCurrentUsername(), metaObject);
    }

    /**
     * 获取当前认证用户名，非请求线程回退为 System
     */
    private String resolveCurrentUsername() {
        try {
            return SecurityUtils.getCurrentUsername();
        } catch (Exception ignored) {
            return "System";
        }
    }
}


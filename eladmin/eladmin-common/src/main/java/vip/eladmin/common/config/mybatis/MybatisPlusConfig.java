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
package vip.eladmin.common.config.mybatis;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import vip.eladmin.common.api.DataScopeProvider;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * @author Zheng Jie
 * @description MyBatis-Plus 拦截器配置（数据权限拦截器须位于分页拦截器之前）
 * @date 2023-06-12
 **/
@Configuration
public class MybatisPlusConfig {

    /**
     * 注册 Mapper 方法 {@link vip.eladmin.common.annotation.DataScope} 注解元数据缓存
     *
     * @return 数据权限注解缓存实例
     */
    @Bean
    public DataScopeMetadataCache dataScopeMetadataCache() {
        return new DataScopeMetadataCache();
    }

    /**
     * MyBatisPlus 拦截器链：先执行带 @DataScope 白名单的数据权限拦截，再执行分页拦截
     */
    @Bean
    public MybatisPlusInterceptor paginationInterceptor(DataScopeMetadataCache metadataCache,
                                                        ObjectProvider<DataScopeProvider> dataScopeProvider) {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        ElDataPermissionHandler dataPermissionHandler = new ElDataPermissionHandler(metadataCache, dataScopeProvider);
        interceptor.addInnerInterceptor(new AnnotationDataPermissionInterceptor(dataPermissionHandler, metadataCache));
        // 添加 MySQL 分页拦截器并限制单页最大条数，防止超大分页打爆内存
        PaginationInnerInterceptor paginationInnerInterceptor = new PaginationInnerInterceptor(DbType.MYSQL);
        paginationInnerInterceptor.setMaxLimit(1000L);
        interceptor.addInnerInterceptor(paginationInnerInterceptor);
        return interceptor;
    }
}

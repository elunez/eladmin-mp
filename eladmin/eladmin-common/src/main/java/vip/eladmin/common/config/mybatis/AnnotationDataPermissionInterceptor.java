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

import com.baomidou.mybatisplus.core.plugins.InterceptorIgnoreHelper;
import com.baomidou.mybatisplus.core.toolkit.PluginUtils;
import com.baomidou.mybatisplus.extension.plugins.inner.DataPermissionInterceptor;
import vip.eladmin.common.model.DataScopeContextHolder;
import org.apache.ibatis.executor.Executor;
import org.apache.ibatis.executor.statement.StatementHandler;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.mapping.SqlCommandType;
import org.apache.ibatis.session.ResultHandler;
import org.apache.ibatis.session.RowBounds;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * 带 @DataScope 注解白名单前置判断的数据权限拦截器。
 * 相比 MP 默认 DataPermissionInterceptor，未标注 @DataScope 的语句直接跳过，不触发 JSqlParser 解析。
 */
public class AnnotationDataPermissionInterceptor extends DataPermissionInterceptor {

    private final DataScopeMetadataCache metadataCache;

    public AnnotationDataPermissionInterceptor(ElDataPermissionHandler handler, DataScopeMetadataCache metadataCache) {
        super(handler);
        this.metadataCache = metadataCache;
    }

    /**
     * 查询执行前拦截：仅对标注了 @DataScope 的语句进行 JSqlParser 解析与条件注入
     */
    @Override
    public void beforeQuery(Executor executor, MappedStatement ms, Object parameter,
                            RowBounds rowBounds, ResultHandler resultHandler, BoundSql boundSql) throws SQLException {
        if (shouldSkip(ms.getId())) {
            return;
        }
        PluginUtils.MPBoundSql mpBs = PluginUtils.mpBoundSql(boundSql);
        mpBs.sql(parserSingle(mpBs.sql(), ms.getId()));
    }

    /**
     * 更新与删除语句预编译前拦截：仅对标注了 @DataScope 的写语句注入数据权限条件
     */
    @Override
    public void beforePrepare(StatementHandler sh, Connection connection, Integer transactionTimeout) {
        PluginUtils.MPStatementHandler mpSh = PluginUtils.mpStatementHandler(sh);
        MappedStatement ms = mpSh.mappedStatement();
        SqlCommandType sct = ms.getSqlCommandType();
        if (sct == SqlCommandType.UPDATE || sct == SqlCommandType.DELETE) {
            if (shouldSkip(ms.getId())) {
                return;
            }
            PluginUtils.MPBoundSql mpBs = mpSh.mPBoundSql();
            mpBs.sql(parserMulti(mpBs.sql(), ms.getId()));
        }
    }

    /**
     * 判断当前语句是否跳过数据权限拦截（上下文忽略、MP @InterceptorIgnore 忽略或未标注 @DataScope）
     *
     * @param mappedStatementId MyBatis MappedStatement 全限定 ID
     * @return true 表示跳过拦截
     */
    private boolean shouldSkip(String mappedStatementId) {
        if (DataScopeContextHolder.isIgnored()) {
            return true;
        }
        if (InterceptorIgnoreHelper.willIgnoreDataPermission(mappedStatementId)) {
            return true;
        }
        return metadataCache.resolve(mappedStatementId) == null;
    }
}

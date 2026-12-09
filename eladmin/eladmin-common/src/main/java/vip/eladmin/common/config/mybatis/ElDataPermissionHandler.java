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

import com.baomidou.mybatisplus.extension.plugins.handler.MultiDataPermissionHandler;
import vip.eladmin.common.annotation.DataScope;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.common.model.ActionDataScope;
import vip.eladmin.common.model.DataScopeContextHolder;
import vip.eladmin.common.api.DataScopeProvider;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import net.sf.jsqlparser.expression.Parenthesis;
import net.sf.jsqlparser.expression.StringValue;
import net.sf.jsqlparser.expression.operators.conditional.OrExpression;
import net.sf.jsqlparser.expression.operators.relational.EqualsTo;
import net.sf.jsqlparser.expression.operators.relational.ExpressionList;
import net.sf.jsqlparser.expression.operators.relational.InExpression;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.schema.Table;
import org.springframework.beans.factory.ObjectProvider;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 基于 @DataScope 注解的 MyBatis-Plus 多表数据权限处理器。
 * 仅对匹配注解目标表/别名的查询片段注入条件，支持派生子查询与多表联查。
 */
public class ElDataPermissionHandler implements MultiDataPermissionHandler {

    private final DataScopeMetadataCache metadataCache;
    private final ObjectProvider<DataScopeProvider> dataScopeProvider;

    public ElDataPermissionHandler(DataScopeMetadataCache metadataCache,
                                   ObjectProvider<DataScopeProvider> dataScopeProvider) {
        this.metadataCache = metadataCache;
        this.dataScopeProvider = dataScopeProvider;
    }

    /**
     * 为匹配 @DataScope 目标表/别名的 SQL 节点生成数据权限 WHERE 条件表达式
     *
     * @param table             当前解析到的表节点
     * @param where             原始 WHERE 表达式
     * @param mappedStatementId MyBatis MappedStatement 全限定 ID
     * @return 追加的过滤表达式；无需过滤或全部权限时返回 null
     */
    @Override
    public Expression getSqlSegment(Table table, Expression where, String mappedStatementId) {
        if (DataScopeContextHolder.isIgnored()) {
            return null;
        }
        DataScope meta = metadataCache.resolve(mappedStatementId);
        if (meta == null || !matchesTargetTable(table, meta)) {
            return null;
        }
        ActionDataScope scope = resolveScopeSafely(meta.permission());
        if (scope == null || scope.isDenied()) {
            return denyExpression();
        }
        if (scope.isAll()) {
            return null;
        }
        return buildScopeExpression(table, meta, scope);
    }

    /**
     * 在防重入忽略上下文中解析当前用户的数据范围，避免查权限自身 SQL 再次触发拦截
     *
     * @param permission 操作权限码
     * @return 当前用户的数据范围上下文
     */
    private ActionDataScope resolveScopeSafely(String permission) {
        DataScopeProvider provider = dataScopeProvider.getIfAvailable();
        if (provider == null) {
            return ActionDataScope.denied(permission, null);
        }
        return DataScopeContextHolder.runIgnore(() -> provider.resolveCurrentScope(permission));
    }

    /**
     * 判断当前 SQL 表节点是否匹配 @DataScope 声明的目标表名与别名
     *
     * @param table 当前表节点
     * @param meta  @DataScope 注解元数据
     * @return true 表示需要对该表注入过滤条件
     */
    private boolean matchesTargetTable(Table table, DataScope meta) {
        if (table == null) {
            return false;
        }
        String expectedTable = stripQuotes(meta.tableName());
        String actualTable = stripQuotes(table.getName());
        if (StringUtils.isNotBlank(expectedTable) && !expectedTable.equalsIgnoreCase(actualTable)) {
            return false;
        }
        String expectedAlias = stripQuotes(meta.deptAlias());
        if (StringUtils.isNotBlank(expectedAlias)) {
            String actualAlias = table.getAlias() == null ? "" : stripQuotes(table.getAlias().getName());
            if (!expectedAlias.equalsIgnoreCase(actualAlias)) {
                return false;
            }
        }
        return true;
    }

    /**
     * 根据部门集合与 SELF 标记拼接 JSqlParser 过滤条件（同时命中时以括号 OR 合并）
     *
     * @param table 当前表节点
     * @param meta  @DataScope 注解元数据
     * @param scope 解析后的数据范围上下文
     * @return 组合后的过滤表达式
     */
    private Expression buildScopeExpression(Table table, DataScope meta, ActionDataScope scope) {
        Expression deptExpr = null;
        if (scope.hasDeptScope() && StringUtils.isNotBlank(meta.deptColumn())) {
            Column deptColumn = buildColumn(table, meta.deptAlias(), meta.deptColumn());
            List<Expression> deptValues = scope.getDeptIds().stream()
                    .map(LongValue::new)
                    .collect(Collectors.toList());
            deptExpr = new InExpression(deptColumn, new ExpressionList(deptValues));
        }

        Expression selfExpr = null;
        if (scope.isSelf() && StringUtils.isNotBlank(meta.userColumn())) {
            String alias = StringUtils.isNotBlank(meta.userAlias()) ? meta.userAlias() : meta.deptAlias();
            Column userColumn = buildColumn(table, alias, meta.userColumn());
            if (meta.selfMatch() == DataScope.SelfMatchType.USER_ID && scope.getOperatorId() != null) {
                selfExpr = new EqualsTo(userColumn, new LongValue(scope.getOperatorId()));
            } else if (meta.selfMatch() == DataScope.SelfMatchType.USERNAME
                    && StringUtils.isNotBlank(scope.getOperatorUsername())) {
                selfExpr = new EqualsTo(userColumn, new StringValue(scope.getOperatorUsername()));
            }
        }

        if (deptExpr != null && selfExpr != null) {
            return new Parenthesis(new OrExpression(deptExpr, selfExpr));
        }
        if (deptExpr != null) {
            return deptExpr;
        }
        if (selfExpr != null) {
            return selfExpr;
        }
        return denyExpression();
    }

    /**
     * 构造带表别名（如有）的 JSqlParser 列对象
     *
     * @param table           当前表节点
     * @param configuredAlias 注解配置的别名
     * @param columnName      列名
     * @return JSqlParser 列引用
     */
    private Column buildColumn(Table table, String configuredAlias, String columnName) {
        String alias = stripQuotes(configuredAlias);
        if (StringUtils.isBlank(alias) && table.getAlias() != null) {
            alias = stripQuotes(table.getAlias().getName());
        }
        if (StringUtils.isNotBlank(alias)) {
            return new Column(alias + "." + columnName.trim());
        }
        return new Column(columnName.trim());
    }

    /**
     * 构造恒假条件（1 = 0），用于无权限时阻断结果返回
     *
     * @return 1 = 0 表达式
     */
    private Expression denyExpression() {
        return new EqualsTo(new LongValue(1), new LongValue(0));
    }

    /**
     * 去除 SQL 标识符首尾空白与反引号
     *
     * @param identifier 表名或别名
     * @return 规范化后的标识符
     */
    private String stripQuotes(String identifier) {
        if (identifier == null) {
            return "";
        }
        return identifier.trim().replace("`", "");
    }
}

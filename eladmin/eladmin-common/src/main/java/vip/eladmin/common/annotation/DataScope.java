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
package vip.eladmin.common.annotation;

import java.lang.annotation.*;

/**
 * 声明式 MyBatis-Plus 数据权限注解。
 * 标注在 Mapper 方法或接口上，未标注的 SQL 会直接跳过拦截器（零 JSqlParser 解析开销）。
 *
 * 示例：
 * - 单表查询：@DataScope(permission = "order:list")
 * - 联表查询：@DataScope(permission = "order:list", tableName = "biz_order", deptAlias = "o", userColumn = "create_by")
 * - 用户表查询：@DataScope(permission = "user:list", tableName = "sys_user", deptAlias = "u", userColumn = "user_id", selfMatch = DataScope.SelfMatchType.USER_ID)
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface DataScope {

    /**
     * 当前查询对应的操作权限码（如 user:list / order:list）
     */
    String permission();

    /**
     * 目标表名（多表联查或派生子查询时建议指定，如 sys_user / biz_order；留空则按别名或主表匹配）
     */
    String tableName() default "";

    /**
     * 部门字段所属表别名（单表无别名留空，多表联查填如 u / o）
     */
    String deptAlias() default "";

    /**
     * 部门 ID 列名（留空表示不拼接部门过滤条件）
     */
    String deptColumn() default "dept_id";

    /**
     * 本人归属字段所属表别名（留空时自动复用 deptAlias）
     */
    String userAlias() default "";

    /**
     * 本人归属字段列名（默认 create_by，用户表等可改为 user_id；留空表示不支持 SELF 匹配）
     */
    String userColumn() default "create_by";

    /**
     * SELF（仅本人）数据范围的匹配方式
     */
    SelfMatchType selfMatch() default SelfMatchType.USERNAME;

    enum SelfMatchType {
        /** 匹配当前登录用户名（适合继承 BaseEntity 的 create_by 列） */
        USERNAME,
        /** 匹配当前登录用户 ID（适合 sys_user.user_id 或业务表 owner_id 列） */
        USER_ID
    }
}

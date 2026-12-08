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

import vip.eladmin.common.annotation.DataScope;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 缓存 MappedStatement ID 到 @DataScope 注解的映射，避免每次 SQL 执行都做反射扫描。
 * 自动兼容 MyBatis-Plus 分页派生计数语句（_mpCount 后缀）。
 */
public class DataScopeMetadataCache {

    private static final String MP_COUNT_SUFFIX = "_mpCount";

    private final ConcurrentMap<String, Optional<DataScope>> cache = new ConcurrentHashMap<>();

    /**
     * 根据 MappedStatement ID 获取对应的 @DataScope 注解（带缓存）
     *
     * @param mappedStatementId MyBatis MappedStatement 全限定 ID
     * @return 命中的 @DataScope 注解，未标注返回 null
     */
    public DataScope resolve(String mappedStatementId) {
        if (mappedStatementId == null || mappedStatementId.isEmpty()) {
            return null;
        }
        return cache.computeIfAbsent(mappedStatementId, this::lookup).orElse(null);
    }

    /**
     * 通过反射查找 Mapper 方法或接口上的 @DataScope 注解（优先方法级，其次接口级）
     *
     * @param mappedStatementId MyBatis MappedStatement 全限定 ID
     * @return 注解包装结果
     */
    private Optional<DataScope> lookup(String mappedStatementId) {
        String normalizedId = mappedStatementId.endsWith(MP_COUNT_SUFFIX)
                ? mappedStatementId.substring(0, mappedStatementId.length() - MP_COUNT_SUFFIX.length())
                : mappedStatementId;
        int lastDot = normalizedId.lastIndexOf('.');
        if (lastDot <= 0 || lastDot >= normalizedId.length() - 1) {
            return Optional.empty();
        }
        String className = normalizedId.substring(0, lastDot);
        String methodName = normalizedId.substring(lastDot + 1);
        try {
            Class<?> mapperClass = Class.forName(className);
            for (Method method : mapperClass.getMethods()) {
                if (method.getName().equals(methodName)) {
                    DataScope methodAnnotation = method.getAnnotation(DataScope.class);
                    if (methodAnnotation != null) {
                        return Optional.of(methodAnnotation);
                    }
                }
            }
            DataScope typeAnnotation = mapperClass.getAnnotation(DataScope.class);
            return Optional.ofNullable(typeAnnotation);
        } catch (ClassNotFoundException ignored) {
            return Optional.empty();
        }
    }
}

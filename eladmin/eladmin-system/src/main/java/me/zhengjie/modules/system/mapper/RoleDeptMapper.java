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
package me.zhengjie.modules.system.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 角色自定义数据权限部门关联 Mapper（仅用于 CUSTOM 范围，严格按勾选部门生效）
 */
@Mapper
public interface RoleDeptMapper {

    /**
     * 查询单个角色绑定的自定义部门 ID 集合
     *
     * @param roleId 角色 ID
     * @return 自定义部门 ID 集合
     */
    Set<Long> findDeptIdsByRoleId(@Param("roleId") Long roleId);

    /**
     * 批量查询多个角色绑定的自定义部门 ID 并集
     *
     * @param roleIds 角色 ID 集合
     * @return 自定义部门 ID 并集
     */
    Set<Long> findDeptIdsByRoleIds(@Param("roleIds") Set<Long> roleIds);

    /**
     * 批量查询角色与部门的关联对（用于列表页一次性回显每个角色的自定义部门）
     *
     * @param roleIds 角色 ID 集合
     * @return 包含 roleId 与 deptId 的映射记录列表
     */
    List<Map<String, Object>> findRoleDeptPairsByRoleIds(@Param("roleIds") Set<Long> roleIds);

    /**
     * 批量写入角色的自定义部门关联记录
     *
     * @param roleId  角色 ID
     * @param deptIds 自定义部门 ID 集合
     */
    void insertData(@Param("roleId") Long roleId, @Param("deptIds") Set<Long> deptIds);

    /**
     * 删除单个角色的全部自定义部门关联记录
     *
     * @param roleId 角色 ID
     */
    void deleteByRoleId(@Param("roleId") Long roleId);

    /**
     * 批量删除多个角色的全部自定义部门关联记录
     *
     * @param roleIds 角色 ID 集合
     */
    void deleteByRoleIds(@Param("roleIds") Set<Long> roleIds);

    /**
     * 统计指定部门集合被角色自定义数据权限引用的次数（删除部门前校验用）
     *
     * @param deptIds 待检查的部门 ID 集合
     * @return 关联记录数
     */
    int countByDeptIds(@Param("deptIds") Set<Long> deptIds);
}

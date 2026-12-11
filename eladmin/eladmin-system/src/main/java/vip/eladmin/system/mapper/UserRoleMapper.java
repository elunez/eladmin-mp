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
package vip.eladmin.system.mapper;

import vip.eladmin.system.model.entity.Role;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * @author Zheng Jie
 * @date 2023-06-20
 */
@Mapper
public interface UserRoleMapper {
    void insertData(@Param("userId") Long userId, @Param("roles") Set<Role> roles);

    void deleteByUserId(@Param("userId") Long userId);

    void deleteByUserIds(@Param("userIds") Set<Long> userIds);

    /**
     * 批量查询多个用户绑定的角色摘要行（userId/roleId/roleName/roleCode）
     *
     * @param userIds 用户 ID 集合
     * @return 用户与角色摘要映射列表
     */
    List<Map<String, Object>> findUserRoleRowsByUserIds(@Param("userIds") Set<Long> userIds);

    /**
     * 批量将多个用户关联到指定角色（幂等忽略已存在记录）
     *
     * @param roleId  角色 ID
     * @param userIds 用户 ID 集合
     */
    void insertUsersForRole(@Param("roleId") Long roleId, @Param("userIds") Set<Long> userIds);

    /**
     * 批量删除指定角色与用户集合的绑定记录
     *
     * @param roleId  角色 ID
     * @param userIds 用户 ID 集合
     */
    void deleteByRoleIdAndUserIds(@Param("roleId") Long roleId, @Param("userIds") Set<Long> userIds);
}

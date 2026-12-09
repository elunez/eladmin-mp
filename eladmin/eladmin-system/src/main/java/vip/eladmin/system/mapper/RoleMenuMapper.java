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

import vip.eladmin.system.model.entity.Menu;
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
public interface RoleMenuMapper {
    void insertData(@Param("roleId") Long roleId, @Param("menus") Set<Menu> menus);

    void deleteByRoleId(@Param("roleId") Long roleId);

    void deleteByRoleIds(@Param("roleIds") Set<Long> roleIds);

    void deleteByMenuId(@Param("menuId") Long menuId);

    /**
     * 批量统计多个角色绑定的菜单数量
     *
     * @param roleIds 角色 ID 集合
     * @return 包含 roleId 与 menuCount 的映射记录列表
     */
    List<Map<String, Object>> countMenusByRoleIds(@Param("roleIds") Set<Long> roleIds);

    /**
     * 按单个角色 ID 查询绑定的菜单 ID 列表
     *
     * @param roleId 角色 ID
     * @return 菜单 ID 列表
     */
    List<Long> findMenuIdsByRoleId(@Param("roleId") Long roleId);
}

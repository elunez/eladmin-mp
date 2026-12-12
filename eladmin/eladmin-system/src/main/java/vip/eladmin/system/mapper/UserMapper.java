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

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import vip.eladmin.common.annotation.DataScope;
import vip.eladmin.common.model.ActionDataScope;
import vip.eladmin.system.model.entity.User;
import vip.eladmin.system.model.query.RoleUserQueryCriteria;
import vip.eladmin.system.model.query.UserQueryCriteria;
import vip.eladmin.system.service.DataScopePermissions;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import java.util.Date;
import java.util.List;
import java.util.Set;

/**
 * 用户数据访问 Mapper（列表与总数查询通过 {@link DataScope} 自动注入数据权限过滤条件）
 *
 * @author Zheng Jie
 * @date 2023-06-20
 */
@Mapper
public interface UserMapper extends BaseMapper<User> {

    /**
     * 按条件统计可见用户总数（自动按 {@code user:list} 数据范围拼接过滤条件）
     *
     * @param criteria 查询条件
     * @return 符合条件的用户总数
     */
    @DataScope(
            permission = DataScopePermissions.USER_LIST,
            tableName = "sys_user",
            deptAlias = "u",
            deptColumn = "dept_id",
            userAlias = "u",
            userColumn = "user_id",
            selfMatch = DataScope.SelfMatchType.USER_ID
    )
    Long countAll(@Param("criteria") UserQueryCriteria criteria);

    /**
     * 按条件查询可见用户列表（自动按 {@code user:list} 数据范围拼接过滤条件）
     *
     * @param criteria 查询条件
     * @return 用户列表
     */
    @DataScope(
            permission = DataScopePermissions.USER_LIST,
            tableName = "sys_user",
            deptAlias = "u",
            deptColumn = "dept_id",
            userAlias = "u",
            userColumn = "user_id",
            selfMatch = DataScope.SelfMatchType.USER_ID
    )
    List<User> findAll(@Param("criteria") UserQueryCriteria criteria);

    /**
     * 按条件分页查询可见用户（自动按 {@code user:list} 数据范围拼接过滤条件）
     *
     * @param criteria 查询条件
     * @param page     MyBatis-Plus 分页对象
     * @return 分页结果
     */
    @DataScope(
            permission = DataScopePermissions.USER_LIST,
            tableName = "sys_user",
            deptAlias = "u",
            deptColumn = "dept_id",
            userAlias = "u",
            userColumn = "user_id",
            selfMatch = DataScope.SelfMatchType.USER_ID
    )
    IPage<User> findAll(@Param("criteria") UserQueryCriteria criteria, Page<Object> page);

    /**
     * 按用户名精确查询用户
     *
     * @param username 用户名
     * @return 用户信息
     */
    User findByUsername(@Param("username") String username);

    /**
     * 按用户名轻量查询账号 ID 与规范用户名（仅用于锁定校验与解锁）
     *
     * @param username 用户名
     * @return 仅包含 id 与 username 的用户对象
     */
    User findBasicByUsername(@Param("username") String username);

    /**
     * 按邮箱精确查询用户
     *
     * @param email 邮箱地址
     * @return 用户信息
     */
    User findByEmail(@Param("email") String email);

    /**
     * 按手机号精确查询用户
     *
     * @param phone 手机号
     * @return 用户信息
     */
    User findByPhone(@Param("phone") String phone);

    /**
     * 更新用户密码及密码修改时间
     *
     * @param username              用户名
     * @param password              加密后的新密码
     * @param lastPasswordResetTime 密码修改时间
     */
    @Select("update sys_user set password = #{password} , pwd_reset_time = #{lastPasswordResetTime} where username = #{username}")
    void updatePass(@Param("username") String username, @Param("password") String password, @Param("lastPasswordResetTime") Date lastPasswordResetTime);

    /**
     * 更新用户绑定邮箱
     *
     * @param username 用户名
     * @param email    新邮箱地址
     */
    @Select("update sys_user set email = #{email} where username = #{username}")
    void updateEmail(@Param("username") String username, @Param("email") String email);

    /**
     * 查询绑定了指定角色的全部用户
     *
     * @param roleId 角色 ID
     * @return 用户列表
     */
    List<User> findByRoleId(@Param("roleId") Long roleId);

    /**
     * 查询通过角色间接拥有指定菜单权限的全部用户
     *
     * @param menuId 菜单 ID
     * @return 用户列表
     */
    List<User> findByMenuId(@Param("menuId") Long menuId);

    /**
     * 统计绑定了指定岗位集合的用户数量
     *
     * @param jobIds 岗位 ID 集合
     * @return 关联用户数
     */
    int countByJobs(@Param("jobIds") Set<Long> jobIds);

    /**
     * 统计归属于指定部门集合的用户数量
     *
     * @param deptIds 部门 ID 集合
     * @return 关联用户数
     */
    int countByDepts(@Param("deptIds") Set<Long> deptIds);

    /**
     * 统计绑定了指定角色集合的用户数量
     *
     * @param roleIds 角色 ID 集合
     * @return 关联用户数
     */
    int countByRoles(@Param("roleIds") Set<Long> roleIds);

    /**
     * 按用户 ID 重置密码并更新密码修改时间
     *
     * @param id        用户 ID
     * @param password  加密后的新密码
     * @param resetTime 重置时间
     * @return 受影响行数
     */
    int resetPwd(@Param("id") Long id, @Param("password") String password, @Param("resetTime") Date resetTime);

    /**
     * 统计持有指定角色编码且处于启用状态的用户数量（用于禁止禁用或移除最后一个超级管理员）
     *
     * @param roleCode 角色编码
     * @return 启用用户数量
     */
    int countEnabledByRoleCode(@Param("roleCode") String roleCode);

    /**
     * 按角色编码查询关联的用户 ID 列表（用于超管菜单缓存清理）
     *
     * @param roleCode 角色编码
     * @return 用户 ID 列表
     */
    List<Long> findIdsByRoleCode(@Param("roleCode") String roleCode);

    /**
     * 分页查询已关联指定角色的用户列表（受操作人数据范围约束）
     *
     * @param roleId   角色 ID
     * @param criteria 查询条件
     * @param scope    可见数据范围
     * @param offset   分页偏移量
     * @param size     每页条数
     * @return 用户列表
     */
    List<User> findAllocatedUsersByRole(@Param("roleId") Long roleId,
                                        @Param("criteria") RoleUserQueryCriteria criteria,
                                        @Param("scope") ActionDataScope scope,
                                        @Param("offset") long offset,
                                        @Param("size") int size);

    /**
     * 统计已关联指定角色的用户总数（受操作人数据范围约束）
     *
     * @param roleId   角色 ID
     * @param criteria 查询条件
     * @param scope    可见数据范围
     * @return 用户总数
     */
    Long countAllocatedUsersByRole(@Param("roleId") Long roleId,
                                   @Param("criteria") RoleUserQueryCriteria criteria,
                                   @Param("scope") ActionDataScope scope);

    /**
     * 分页查询未关联指定角色、可供添加的用户列表
     *
     * @param roleId            角色 ID
     * @param criteria          查询条件
     * @param scope             分配角色数据范围
     * @param operatorId        当前操作人 ID（排除自身）
     * @param excludeSuperAdmin 非超管操作时排除持有超管角色的用户
     * @param offset            分页偏移量
     * @param size              每页条数
     * @return 用户列表
     */
    List<User> findUnallocatedUsersByRole(@Param("roleId") Long roleId,
                                          @Param("criteria") RoleUserQueryCriteria criteria,
                                          @Param("scope") ActionDataScope scope,
                                          @Param("operatorId") Long operatorId,
                                          @Param("excludeSuperAdmin") boolean excludeSuperAdmin,
                                          @Param("offset") long offset,
                                          @Param("size") int size);

    /**
     * 统计未关联指定角色、可供添加的用户总数
     *
     * @param roleId            角色 ID
     * @param criteria          查询条件
     * @param scope             分配角色数据范围
     * @param operatorId        当前操作人 ID
     * @param excludeSuperAdmin 非超管操作时排除持有超管角色的用户
     * @return 用户总数
     */
    Long countUnallocatedUsersByRole(@Param("roleId") Long roleId,
                                     @Param("criteria") RoleUserQueryCriteria criteria,
                                     @Param("scope") ActionDataScope scope,
                                     @Param("operatorId") Long operatorId,
                                     @Param("excludeSuperAdmin") boolean excludeSuperAdmin);
}

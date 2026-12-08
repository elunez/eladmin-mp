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
package vip.eladmin.system.model.entity;

import com.alibaba.fastjson2.annotation.JSONField;
import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.annotations.ApiModelProperty;
import lombok.Getter;
import lombok.Setter;
import vip.eladmin.common.base.BaseEntity;
import vip.eladmin.common.enums.DataScopeEnum;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.NotNull;
import java.io.Serializable;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 角色
 * @author Zheng Jie
 * @date 2018-11-22
 */
@Getter
@Setter
@TableName("sys_role")
public class Role extends BaseEntity implements Serializable {

    @NotNull(groups = {Update.class})
    @TableId(value="role_id", type = IdType.AUTO)
    @ApiModelProperty(value = "ID", hidden = true)
    private Long id;

    @TableField(exist = false)
    @ApiModelProperty(value = "用户", hidden = true)
    private Set<User> users;

    @TableField(exist = false)
    @ApiModelProperty(value = "菜单")
    private Set<Menu> menus;

    @TableField(exist = false)
    @ApiModelProperty(value = "菜单ID集合（用于一站式编辑提交与回显）")
    private Set<Long> menuIds;

    @TableField(exist = false)
    @ApiModelProperty(value = "自定义数据权限部门ID集合（CUSTOM 时生效）")
    private Set<Long> deptIds;

    @JSONField(serialize = false, deserialize = false)
    @TableField(value = "assignable_role_ids", updateStrategy = FieldStrategy.IGNORED)
    @ApiModelProperty(value = "可分配目标角色ID持久化字段（逗号分隔）", hidden = true)
    private String assignableRoleIdsRaw;

    @TableField(exist = false)
    @ApiModelProperty(value = "可分配目标角色ID白名单")
    private Set<Long> assignableRoleIds;

    @TableField(exist = false)
    @ApiModelProperty(value = "可分配目标角色名称摘要（列表展示用）", hidden = true)
    private List<String> assignableRoleNames;

    @NotBlank
    @ApiModelProperty(value = "名称", hidden = true)
    private String name;

    @ApiModelProperty(value = "数据范围：ALL/DEPT_AND_CHILD/DEPT/CUSTOM/SELF")
    private String dataScope = DataScopeEnum.DEPT.getCode();

    @ApiModelProperty(value = "描述")
    private String description;

    /**
     * 将数据库中逗号分隔的 ID 字符串解析为有序去重的 ID 集合
     *
     * @param raw 逗号分隔的 ID 原始字符串（如 {@code "1,2,3"}）
     * @return 解析后的 ID 集合，空串或 {@code null} 时返回空集合
     */
    public static Set<Long> parseIdList(String raw) {
        Set<Long> result = new LinkedHashSet<>();
        if (raw == null || raw.trim().isEmpty()) {
            return result;
        }
        for (String token : raw.split(",")) {
            String trimmed = token.trim();
            if (!trimmed.isEmpty()) {
                result.add(Long.valueOf(trimmed));
            }
        }
        return result;
    }

    /**
     * 将 ID 集合去重并升序排序后拼接为逗号分隔字符串，便于持久化存储
     *
     * @param ids 待拼接的 ID 集合
     * @return 逗号分隔字符串；集合为空或无有效 ID 时返回 {@code null}
     */
    public static String joinIdList(Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        String joined = ids.stream()
                .filter(Objects::nonNull)
                .distinct()
                .sorted()
                .map(String::valueOf)
                .collect(Collectors.joining(","));
        return joined.isEmpty() ? null : joined;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        Role role = (Role) o;
        return Objects.equals(id, role.id);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id);
    }
}

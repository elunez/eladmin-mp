package vip.eladmin.system.model.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.annotations.ApiModelProperty;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import vip.eladmin.common.base.BaseEntity;
import vip.eladmin.system.model.resp.NoticeUserOptionVo;

import java.io.Serializable;
import java.sql.Timestamp;
import java.util.List;

/**
 * 系统通知公告实体
 */
@Getter
@Setter
@NoArgsConstructor
@TableName("sys_notice")
public class SysNotice extends BaseEntity implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "notice_id", type = IdType.AUTO)
    @ApiModelProperty(value = "通知 ID")
    private Long id;

    @ApiModelProperty(value = "标题")
    private String title;

    @ApiModelProperty(value = "类型：NOTICE 通知 / ANNOUNCEMENT 公告")
    private String type;

    @ApiModelProperty(value = "级别：NORMAL 普通 / IMPORTANT 重要 / URGENT 紧急")
    private String level;

    @ApiModelProperty(value = "内容")
    private String content;

    @ApiModelProperty(value = "推送范围：ALL 全部用户 / USER 指定用户")
    private String targetType;

    @TableField(updateStrategy = FieldStrategy.IGNORED)
    @ApiModelProperty(value = "指定接收用户 ID 列表（逗号分隔）")
    private String targetUserIds;

    @ApiModelProperty(value = "状态：DRAFT 草稿 / PUBLISHED 已发布 / REVOKED 已撤回")
    private String status;

    @ApiModelProperty(value = "发布轮次（0 为初始数据）")
    private int publishVersion;

    @ApiModelProperty(value = "发布时间")
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Timestamp publishTime;

    @TableField(updateStrategy = FieldStrategy.IGNORED)
    @ApiModelProperty(value = "撤回时间")
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd HH:mm:ss")
    private Timestamp revokeTime;

    @TableField(exist = false)
    @ApiModelProperty(value = "已读人数")
    private Integer readCount;

    @TableField(exist = false)
    @ApiModelProperty(value = "指定接收人数（全员公告为 null）")
    private Integer targetCount;

    @TableField(exist = false)
    @ApiModelProperty(value = "指定接收用户 ID 集合")
    private List<Long> targetUserIdList;

    @TableField(exist = false)
    @ApiModelProperty(value = "指定接收用户摘要列表")
    private List<NoticeUserOptionVo> targetUsers;
}

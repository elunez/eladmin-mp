package vip.eladmin.system.model.query;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import java.sql.Timestamp;
import java.util.List;

/**
 * 通知公告管理查询条件
 */
@Data
public class SysNoticeQueryCriteria {

    @ApiModelProperty(value = "模糊查询（标题/内容）")
    private String blurry;

    @ApiModelProperty(value = "类型：NOTICE / ANNOUNCEMENT")
    private String type;

    @ApiModelProperty(value = "级别：NORMAL / IMPORTANT / URGENT")
    private String level;

    @ApiModelProperty(value = "状态：DRAFT / PUBLISHED / REVOKED")
    private String status;

    @ApiModelProperty(value = "创建时间范围")
    private List<Timestamp> createTime;

    @ApiModelProperty(value = "页码", example = "1")
    private Integer page = 1;

    @ApiModelProperty(value = "每页数据量", example = "10")
    private Integer size = 10;
}

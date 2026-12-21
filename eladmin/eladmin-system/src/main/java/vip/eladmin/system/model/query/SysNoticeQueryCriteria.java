package vip.eladmin.system.model.query;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.sql.Timestamp;
import java.util.List;

/**
 * 通知公告管理查询条件
 */
@Data
public class SysNoticeQueryCriteria {

    @Schema(description = "模糊查询（标题/内容）")
    private String blurry;

    @Schema(description = "类型：NOTICE / ANNOUNCEMENT")
    private String type;

    @Schema(description = "级别：NORMAL / IMPORTANT / URGENT")
    private String level;

    @Schema(description = "状态：DRAFT / PUBLISHED / REVOKED")
    private String status;

    @Schema(description = "创建时间范围")
    private List<Timestamp> createTime;

    @Schema(description = "页码", example = "1")
    private Integer page = 1;

    @Schema(description = "每页数据量", example = "10")
    private Integer size = 10;
}

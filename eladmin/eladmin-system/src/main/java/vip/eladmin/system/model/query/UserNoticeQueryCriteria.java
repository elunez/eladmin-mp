package vip.eladmin.system.model.query;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 个人站内信查询条件
 */
@Data
public class UserNoticeQueryCriteria {

    @Schema(description = "类型：NOTICE / ANNOUNCEMENT")
    private String type;

    @Schema(description = "已读状态：true 已读 / false 未读")
    private Boolean read;

    @Schema(description = "页码", example = "1")
    private Integer page = 1;

    @Schema(description = "每页数据量", example = "10")
    private Integer size = 10;
}

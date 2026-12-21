package vip.eladmin.system.model.query;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.sql.Timestamp;
import java.util.List;

/**
 * 系统登录日志查询条件
 */
@Data
public class SysLoginLogQueryCriteria {

    @Schema(description = "模糊查询（用户名/IP/地点/消息）")
    private String blurry;

    @Schema(description = "用户名精确过滤")
    private String username;

    @Schema(description = "登录状态")
    private Boolean status;

    @Schema(description = "登录时间范围")
    private List<Timestamp> createTime;

    @Schema(description = "页码", example = "1")
    private Integer page = 1;

    @Schema(description = "每页数据量", example = "10")
    private Integer size = 10;
}

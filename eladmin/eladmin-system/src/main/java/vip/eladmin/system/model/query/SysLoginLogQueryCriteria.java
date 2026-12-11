package vip.eladmin.system.model.query;

import io.swagger.annotations.ApiModelProperty;
import lombok.Data;

import java.sql.Timestamp;
import java.util.List;

/**
 * 系统登录日志查询条件
 */
@Data
public class SysLoginLogQueryCriteria {

    @ApiModelProperty(value = "模糊查询（用户名/IP/地点/消息）")
    private String blurry;

    @ApiModelProperty(value = "用户名精确过滤")
    private String username;

    @ApiModelProperty(value = "登录状态")
    private Boolean status;

    @ApiModelProperty(value = "登录时间范围")
    private List<Timestamp> createTime;

    @ApiModelProperty(value = "页码", example = "1")
    private Integer page = 1;

    @ApiModelProperty(value = "每页数据量", example = "10")
    private Integer size = 10;
}

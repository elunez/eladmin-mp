package vip.eladmin.modules.maint.service.dto;

import lombok.Data;

import javax.validation.constraints.Max;
import javax.validation.constraints.Min;
import javax.validation.constraints.NotBlank;
import javax.validation.constraints.Size;

@Data
public class MaintSample {

    @Size(max = 36)
    private String id;

    @NotBlank(message = "请输入样例名称")
    @Size(max = 100)
    private String name;

    @NotBlank(message = "请输入样例地址或目录")
    @Size(max = 255)
    private String location;

    @Min(value = 1, message = "端口必须在 1 到 65535 之间")
    @Max(value = 65535, message = "端口必须在 1 到 65535 之间")
    private Integer port;

    @Size(max = 64)
    private String account;
}

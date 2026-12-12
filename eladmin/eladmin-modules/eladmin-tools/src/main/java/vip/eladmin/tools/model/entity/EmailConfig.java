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
package vip.eladmin.tools.model.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.annotations.ApiModelProperty;
import lombok.Data;
import javax.validation.constraints.NotBlank;
import java.io.Serializable;

/**
 * 邮件配置实体（tool_email_config 单行覆盖存储）
 *
 * @author Zheng Jie
 * @date 2018-12-26
 */
@Data
@TableName("tool_email_config")
public class EmailConfig implements Serializable {

    @TableId("config_id")
    private Long id;

    @NotBlank
    @ApiModelProperty(value = "邮件服务器SMTP地址")
    private String host;

    @NotBlank
    @ApiModelProperty(value = "SMTP端口")
    private String port;

    @NotBlank
    @ApiModelProperty(value = "发件人显示名称")
    private String user;

    @NotBlank
    @ApiModelProperty(value = "SMTP密码或授权码")
    private String pass;

    @NotBlank
    @ApiModelProperty(value = "发件人邮箱")
    private String fromUser;

    @ApiModelProperty(value = "SMTP登录账号，留空默认使用发件人邮箱")
    private String authUser;

    @ApiModelProperty(value = "加密方式（SSL/STARTTLS/NONE）")
    private String securityType = "SSL";
}

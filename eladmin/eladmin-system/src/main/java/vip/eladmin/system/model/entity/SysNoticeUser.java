package vip.eladmin.system.model.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.sql.Timestamp;

/**
 * 用户通知阅读记录实体
 */
@Getter
@Setter
@NoArgsConstructor
@TableName("sys_notice_user")
public class SysNoticeUser implements Serializable {

    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description = "通知 ID")
    private Long noticeId;

    @Schema(description = "用户 ID")
    private Long userId;

    private int publishVersion;

    @Schema(description = "是否已读")
    private Boolean isRead;

    @Schema(description = "阅读时间")
    private Timestamp readTime;
}

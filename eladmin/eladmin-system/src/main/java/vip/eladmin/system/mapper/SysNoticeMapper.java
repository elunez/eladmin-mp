package vip.eladmin.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import vip.eladmin.system.model.entity.SysNotice;
import vip.eladmin.system.model.query.SysNoticeQueryCriteria;
import vip.eladmin.system.model.query.UserNoticeQueryCriteria;
import vip.eladmin.system.model.resp.NoticeUserOptionVo;
import vip.eladmin.system.model.resp.UserNoticeVo;

import java.util.Collection;
import java.util.List;
import java.util.Set;

/**
 * 系统通知公告 Mapper
 */
@Mapper
public interface SysNoticeMapper extends BaseMapper<SysNotice> {

    /** 查询单条公告并加写锁，用于变更发布状态或编辑。 */
    SysNotice findForUpdate(@Param("id") Long id);

    /** 按 ID 集合查询并锁定通知公告，用于批量删除前检查状态。 */
    List<SysNotice> findAllForUpdate(@Param("ids") Set<Long> ids);

    /**
     * 管理端分页查询通知公告
     */
    IPage<SysNotice> queryAll(@Param("criteria") SysNoticeQueryCriteria criteria, Page<SysNotice> page);

    /**
     * 分页查询指定用户的个人站内信列表
     */
    IPage<UserNoticeVo> queryMine(@Param("userId") Long userId,
                                  @Param("criteria") UserNoticeQueryCriteria criteria,
                                  Page<UserNoticeVo> page);

    /**
     * 统计指定用户当前未读消息总数
     */
    long countUnread(@Param("userId") Long userId);

    /**
     * 查询单条对指定用户可见的已发布通知详情
     */
    UserNoticeVo findMineById(@Param("noticeId") Long noticeId, @Param("userId") Long userId);

    /**
     * 按关键字搜索启用的可选接收用户（最多返回 50 条脱敏记录）
     */
    List<NoticeUserOptionVo> findSelectableUsers(@Param("blurry") String blurry);

    /**
     * 按 ID 集合查询启用的用户信息（用于校验与编辑回显）
     */
    List<NoticeUserOptionVo> findEnabledUsersByIds(@Param("userIds") Collection<Long> userIds);
}

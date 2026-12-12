package vip.eladmin.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.annotations.MapKey;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import vip.eladmin.system.model.entity.SysNoticeUser;
import vip.eladmin.system.model.resp.NoticeReaderVo;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * 用户通知阅读记录 Mapper
 */
@Mapper
public interface SysNoticeUserMapper extends BaseMapper<SysNoticeUser> {

    /**
     * 批量幂等插入指定用户的未读接收记录
     */
    void insertIgnoreBatch(@Param("noticeId") Long noticeId, @Param("version") int version, @Param("userIds") Collection<Long> userIds);

    /**
     * 批量统计通知已读人数（key: noticeId, value: Map{noticeId, readCount}）
     */
    @MapKey("noticeId")
    List<Map<String, Object>> countReadByNoticeIds(@Param("noticeIds") Collection<Long> noticeIds);

    /**
     * 标记单条通知为已读（无记录时自动插入全员公告的已读记录）
     */
    void upsertRead(@Param("noticeId") Long noticeId, @Param("userId") Long userId,
                   @Param("version") int version);

    /**
     * 将当前用户已有未读接收记录批量置为已读
     */
    void markExistingReadByUser(@Param("userId") Long userId);

    /**
     * 为当前用户尚未生成阅读记录的已发布全员公告补写已读记录
     */
    void insertUnreadAllNoticesByUser(@Param("userId") Long userId);

    /**
     * 按通知 ID 集合清理关联阅读记录
     */
    void deleteByNoticeIds(@Param("noticeIds") Collection<Long> noticeIds);

    /**
     * 分页查询指定通知的已读用户明细
     */
    IPage<NoticeReaderVo> queryReaders(@Param("noticeId") Long noticeId,
                                       @Param("blurry") String blurry,
                                          @Param("history") boolean history,
                                       Page<NoticeReaderVo> page);
}

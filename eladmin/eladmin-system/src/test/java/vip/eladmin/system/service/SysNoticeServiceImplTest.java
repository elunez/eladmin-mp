package vip.eladmin.system.service;

import cn.hutool.jwt.JWTUtil;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.model.PageResult;
import vip.eladmin.system.mapper.SysNoticeMapper;
import vip.eladmin.system.mapper.SysNoticeUserMapper;
import vip.eladmin.system.model.entity.SysNotice;
import vip.eladmin.system.model.req.NoticeSaveReq;
import vip.eladmin.system.model.resp.NoticeReaderVo;
import vip.eladmin.system.model.resp.NoticeUserOptionVo;
import vip.eladmin.system.model.resp.UserNoticeVo;
import vip.eladmin.system.service.impl.SysNoticeServiceImpl;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * {@link SysNoticeServiceImpl} 状态流转、定向校验与已读处理单元测试
 */
@ExtendWith(MockitoExtension.class)
class SysNoticeServiceImplTest {

    @Mock
    private SysNoticeMapper sysNoticeMapper;

    @Mock
    private SysNoticeUserMapper sysNoticeUserMapper;

    private SysNoticeServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new SysNoticeServiceImpl(sysNoticeMapper, sysNoticeUserMapper);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void createValidatesTargetUsersAndClearsForAll() {
        NoticeSaveReq invalidTargetReq = buildSaveReq(null, "测试通知", "NOTICE", "NORMAL", "正文", "USER", null);
        assertThrows(BadRequestException.class, () -> service.create(invalidTargetReq));

        NoticeSaveReq invalidTypeReq = buildSaveReq(null, "测试通知", "OTHER", "NORMAL", "正文", "ALL", null);
        assertThrows(BadRequestException.class, () -> service.create(invalidTypeReq));

        NoticeSaveReq allReq = buildSaveReq(null, "全员公告", "ANNOUNCEMENT", "IMPORTANT", "欢迎使用", "ALL", Arrays.asList(1L, 2L));
        SysNotice created = service.create(allReq);
        assertEquals(SysNoticeServiceImpl.STATUS_DRAFT, created.getStatus());
        assertNull(created.getTargetUserIds());
        verify(sysNoticeMapper).insert(created);
    }

    @Test
    void updateAndDeleteRejectPublishedNotices() {
        SysNotice published = new SysNotice();
        published.setId(5L);
        published.setStatus(SysNoticeServiceImpl.STATUS_PUBLISHED);

        when(sysNoticeMapper.findForUpdate(5L)).thenReturn(published);
        NoticeSaveReq editReq = buildSaveReq(5L, "改标题", "NOTICE", "NORMAL", "内容", "ALL", null);
        assertThrows(BadRequestException.class, () -> service.update(editReq));

        when(sysNoticeMapper.findAllForUpdate(Collections.singleton(5L))).thenReturn(Collections.singletonList(published));
        assertThrows(BadRequestException.class, () -> service.delete(Collections.singleton(5L)));
        verify(sysNoticeMapper, never()).deleteBatchIds(any());
    }

    @Test
    void republishCreatesNewRecipientRecordsWithoutRemovingHistory() {
        SysNotice draft = new SysNotice();
        draft.setId(8L);
        draft.setTitle("定向站内信");
        draft.setType(SysNoticeServiceImpl.TYPE_NOTICE);
        draft.setLevel(SysNoticeServiceImpl.LEVEL_URGENT);
        draft.setContent("请尽快确认任务");
        draft.setTargetType(SysNoticeServiceImpl.TARGET_USER);
        draft.setTargetUserIds("2,3");
        draft.setStatus(SysNoticeServiceImpl.STATUS_DRAFT);

        NoticeUserOptionVo u2 = new NoticeUserOptionVo();
        u2.setId(2L);
        NoticeUserOptionVo u3 = new NoticeUserOptionVo();
        u3.setId(3L);

        when(sysNoticeMapper.findForUpdate(8L)).thenReturn(draft);
        when(sysNoticeMapper.findEnabledUsersByIds(Arrays.asList(2L, 3L))).thenReturn(Arrays.asList(u2, u3));

        service.publish(8L);

        assertEquals(SysNoticeServiceImpl.STATUS_PUBLISHED, draft.getStatus());
        assertNotNull(draft.getPublishTime());
        verify(sysNoticeUserMapper).insertIgnoreBatch(8L, 1, Arrays.asList(2L, 3L));
        verify(sysNoticeMapper).updateById(draft);

        service.revoke(8L);
        assertEquals(SysNoticeServiceImpl.STATUS_REVOKED, draft.getStatus());
        assertNotNull(draft.getRevokeTime());

        draft.setTargetUserIds("3");
        when(sysNoticeMapper.findEnabledUsersByIds(Collections.singletonList(3L))).thenReturn(Collections.singletonList(u3));
        service.publish(8L);

        assertEquals(2, draft.getPublishVersion());
        assertNull(draft.getRevokeTime());
        verify(sysNoticeUserMapper).insertIgnoreBatch(8L, 2, Collections.singletonList(3L));
        verify(sysNoticeUserMapper, never()).deleteByNoticeIds(any());
    }

    @Test
    void getMineDetailEnforcesVisibilityAndMarksRead() {
        String token = JWTUtil.createToken(Collections.<String, Object>singletonMap("userId", 10L),
                "test-secret".getBytes(StandardCharsets.UTF_8));
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken("alice", token, AuthorityUtils.NO_AUTHORITIES));

        when(sysNoticeMapper.findMineById(99L, 10L)).thenReturn(null);
        assertThrows(BadRequestException.class, () -> service.getMineDetail(99L));

        UserNoticeVo visible = new UserNoticeVo();
        visible.setId(1L);
        visible.setTitle("公告");
        visible.setRead(Boolean.FALSE);
        when(sysNoticeMapper.findMineById(1L, 10L)).thenReturn(visible);

        UserNoticeVo detail = service.getMineDetail(1L);
        assertEquals(Boolean.FALSE, detail.getRead());
        assertNotNull(detail.getReadTime());
        verify(sysNoticeUserMapper).upsertRead(eq(1L), eq(10L), eq(0));

        service.markAllRead();
        verify(sysNoticeUserMapper).markExistingReadByUser(10L);
        verify(sysNoticeUserMapper).insertUnreadAllNoticesByUser(10L);
    }

    @Test
    void deleteRemovesDraftAndReadRecords() {
        SysNotice draft = new SysNotice();
        draft.setId(6L);
        draft.setStatus(SysNoticeServiceImpl.STATUS_REVOKED);
        HashSet<Long> ids = new HashSet<>(Collections.singletonList(6L));
        when(sysNoticeMapper.findAllForUpdate(ids)).thenReturn(Collections.singletonList(draft));

        service.delete(ids);

        verify(sysNoticeUserMapper).deleteByNoticeIds(ids);
        verify(sysNoticeMapper).deleteBatchIds(ids);
    }

    @Test
    void createSanitizesHtmlAndRejectsEmptyRichText() {
        NoticeSaveReq emptyRichReq = buildSaveReq(null, "空白公告", "ANNOUNCEMENT", "NORMAL", "<p><br>&nbsp;</p>", "ALL", null);
        assertThrows(BadRequestException.class, () -> service.create(emptyRichReq));

        NoticeSaveReq xssReq = buildSaveReq(null, "含脚本公告", "NOTICE", "IMPORTANT",
                "<script>alert(1)</script><p onclick=\"alert(2)\">安全<strong>正文</strong></p>", "ALL", null);
        SysNotice saved = service.create(xssReq);
        assertFalse(saved.getContent().contains("<script"));
        assertFalse(saved.getContent().contains("onclick"));
        assertTrue(saved.getContent().contains("<strong>正文</strong>"));

        NoticeSaveReq imageOnlyReq = buildSaveReq(null, "图片公告", "NOTICE", "NORMAL",
                "<p><img src=\"/file/pic/demo.png\" onerror=\"alert(1)\"></p>", "ALL", null);
        SysNotice savedImage = service.create(imageOnlyReq);
        assertTrue(savedImage.getContent().contains("<img"));
        assertFalse(savedImage.getContent().contains("onerror"));
    }

    @Test
    void queryReadersValidatesNoticeAndDelegatesToMapper() {
        Page<NoticeReaderVo> page = new Page<>(1, 10);
        when(sysNoticeMapper.selectById(99L)).thenReturn(null);
        assertThrows(BadRequestException.class, () -> service.queryReaders(99L, "admin", false, page));

        SysNotice existing = new SysNotice();
        existing.setId(1L);
        when(sysNoticeMapper.selectById(1L)).thenReturn(existing);

        NoticeReaderVo reader = new NoticeReaderVo();
        reader.setUserId(1L);
        reader.setUsername("admin");
        reader.setNickName("管理员");
        reader.setDeptName("研发部");
        reader.setReadTime(new Timestamp(System.currentTimeMillis()));

        Page<NoticeReaderVo> mpResult = new Page<>(1, 10, 1);
        mpResult.setRecords(Collections.singletonList(reader));
        when(sysNoticeUserMapper.queryReaders(1L, "admin", false, page)).thenReturn(mpResult);

        PageResult<NoticeReaderVo> result = service.queryReaders(1L, " admin ", false, page);
        assertEquals(1L, result.getTotalElements());
        assertEquals(1, result.getContent().size());
        assertEquals("admin", result.getContent().get(0).getUsername());
        verify(sysNoticeUserMapper).queryReaders(1L, "admin", false, page);
    }

    @Test
    void createAndPublishAndUpdateAndPublishWorkAtomically() {
        NoticeUserOptionVo u2 = new NoticeUserOptionVo();
        u2.setId(2L);
        when(sysNoticeMapper.findEnabledUsersByIds(Collections.singletonList(2L)))
                .thenReturn(Collections.singletonList(u2));
        doAnswer(invocation -> {
            SysNotice entity = invocation.getArgument(0);
            entity.setId(10L);
            return 1;
        }).when(sysNoticeMapper).insert(any(SysNotice.class));

        NoticeSaveReq createReq = buildSaveReq(null, "即时发布", "NOTICE", "IMPORTANT",
                "<p>立即送达</p>", "USER", Collections.singletonList(2L));
        SysNotice created = service.createAndPublish(createReq);

        assertEquals(SysNoticeServiceImpl.STATUS_PUBLISHED, created.getStatus());
        assertNotNull(created.getPublishTime());
        verify(sysNoticeUserMapper).insertIgnoreBatch(10L, 1, Collections.singletonList(2L));
        verify(sysNoticeMapper).updateById(created);

        SysNotice draft = new SysNotice();
        draft.setId(11L);
        draft.setStatus(SysNoticeServiceImpl.STATUS_DRAFT);
        when(sysNoticeMapper.findForUpdate(11L)).thenReturn(draft);

        NoticeSaveReq updateReq = buildSaveReq(11L, "修订后发布", "ANNOUNCEMENT", "NORMAL",
                "<p>全员可见</p>", "ALL", null);
        service.updateAndPublish(updateReq);

        assertEquals(SysNoticeServiceImpl.STATUS_PUBLISHED, draft.getStatus());
        assertEquals("修订后发布", draft.getTitle());
        assertNotNull(draft.getPublishTime());
        verify(sysNoticeMapper, times(2)).updateById(draft);
    }

    private NoticeSaveReq buildSaveReq(Long id, String title, String type, String level,
                                       String content, String targetType, java.util.List<Long> targetUserIds) {
        NoticeSaveReq req = new NoticeSaveReq();
        req.setId(id);
        req.setTitle(title);
        req.setType(type);
        req.setLevel(level);
        req.setContent(content);
        req.setTargetType(targetType);
        req.setTargetUserIds(targetUserIds);
        return req;
    }
}

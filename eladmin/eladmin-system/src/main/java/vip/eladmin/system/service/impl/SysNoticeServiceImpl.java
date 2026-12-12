package vip.eladmin.system.service.impl;

import cn.hutool.http.HtmlUtil;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import vip.eladmin.common.exception.BadRequestException;
import vip.eladmin.common.model.PageResult;
import vip.eladmin.common.utils.PageUtil;
import vip.eladmin.common.utils.SecurityUtils;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.common.websocket.MsgType;
import vip.eladmin.common.websocket.SocketMsg;
import vip.eladmin.common.websocket.WebSocketServer;
import vip.eladmin.system.mapper.SysNoticeMapper;
import vip.eladmin.system.mapper.SysNoticeUserMapper;
import vip.eladmin.system.model.entity.SysNotice;
import vip.eladmin.system.model.query.SysNoticeQueryCriteria;
import vip.eladmin.system.model.query.UserNoticeQueryCriteria;
import vip.eladmin.system.model.req.NoticeSaveReq;
import vip.eladmin.system.model.resp.NoticeReaderVo;
import vip.eladmin.system.model.resp.NoticeUserOptionVo;
import vip.eladmin.system.model.resp.UserNoticeVo;
import vip.eladmin.system.service.SysNoticeService;

import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 系统通知公告与站内信服务实现
 */
@Service
@RequiredArgsConstructor
public class SysNoticeServiceImpl extends ServiceImpl<SysNoticeMapper, SysNotice> implements SysNoticeService {

    public static final String TYPE_NOTICE = "NOTICE";
    public static final String TYPE_ANNOUNCEMENT = "ANNOUNCEMENT";

    public static final String LEVEL_NORMAL = "NORMAL";
    public static final String LEVEL_IMPORTANT = "IMPORTANT";
    public static final String LEVEL_URGENT = "URGENT";

    public static final String TARGET_ALL = "ALL";
    public static final String TARGET_USER = "USER";

    public static final String STATUS_DRAFT = "DRAFT";
    public static final String STATUS_PUBLISHED = "PUBLISHED";
    public static final String STATUS_REVOKED = "REVOKED";

    private static final Set<String> ALLOWED_TYPES = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(TYPE_NOTICE, TYPE_ANNOUNCEMENT)));
    private static final Set<String> ALLOWED_LEVELS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(LEVEL_NORMAL, LEVEL_IMPORTANT, LEVEL_URGENT)));
    private static final Set<String> ALLOWED_TARGETS = Collections.unmodifiableSet(
            new HashSet<>(Arrays.asList(TARGET_ALL, TARGET_USER)));

    private static final int MAX_CONTENT_LENGTH = 50000;
    private static final Pattern DANGEROUS_BLOCK_PATTERN = Pattern.compile(
            "<\\s*(script|iframe|object|embed|style|svg|math)\\b[^>]*>.*?<\\s*/\\s*\\1\\s*>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern DANGEROUS_SELF_CLOSING_PATTERN = Pattern.compile(
            "<\\s*(script|iframe|object|embed|meta|link|base)\\b[^>]*/?>",
            Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    private static final Pattern INLINE_EVENT_QUOTED_PATTERN = Pattern.compile(
            "\\s+on[a-z]+\\s*=\\s*(\"[^\"]*\"|'[^']*')",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern INLINE_EVENT_UNQUOTED_PATTERN = Pattern.compile(
            "\\s+on[a-z]+\\s*=\\s*[^\\s>]+",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern DANGEROUS_URI_PATTERN = Pattern.compile(
            "(javascript|vbscript)\\s*:|data\\s*:\\s*text/html",
            Pattern.CASE_INSENSITIVE);

    private final SysNoticeMapper sysNoticeMapper;
    private final SysNoticeUserMapper sysNoticeUserMapper;

    @Override
    public PageResult<SysNotice> queryAll(SysNoticeQueryCriteria criteria, Page<SysNotice> page) {
        IPage<SysNotice> result = sysNoticeMapper.queryAll(criteria, page);
        List<SysNotice> records = result == null ? null : result.getRecords();
        enrichAdminSummaries(records);
        return PageUtil.toPage(result);
    }

    @Override
    public SysNotice getDetail(Long id) {
        SysNotice notice = requireNotice(id);
        enrichAdminSummaries(Collections.singletonList(notice));
        List<Long> targetUserIds = notice.getTargetUserIdList();
        if (TARGET_USER.equals(notice.getTargetType()) && targetUserIds != null && !targetUserIds.isEmpty()) {
            notice.setTargetUsers(sysNoticeMapper.findEnabledUsersByIds(targetUserIds));
        } else {
            notice.setTargetUsers(Collections.<NoticeUserOptionVo>emptyList());
        }
        return notice;
    }

    @Override
    public PageResult<NoticeReaderVo> queryReaders(Long id, String blurry, boolean history, Page<NoticeReaderVo> page) {
        requireNotice(id);
        String keyword = blurry == null ? null : blurry.trim();
        return PageUtil.toPage(sysNoticeUserMapper.queryReaders(id, keyword, history, page));
    }

    @Override
    public List<NoticeUserOptionVo> searchSelectableUsers(String blurry) {
        String trimmed = blurry == null ? null : blurry.trim();
        return sysNoticeMapper.findSelectableUsers(trimmed);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysNotice create(NoticeSaveReq req) {
        SysNotice notice = new SysNotice();
        applyAndValidateSaveReq(notice, req);
        notice.setStatus(STATUS_DRAFT);
        notice.setPublishTime(null);
        notice.setRevokeTime(null);
        sysNoticeMapper.insert(notice);
        return notice;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysNotice createAndPublish(NoticeSaveReq req) {
        SysNotice notice = create(req);
        publishNoticeEntity(notice);
        return notice;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(NoticeSaveReq req) {
        applyUpdate(req);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateAndPublish(NoticeSaveReq req) {
        SysNotice existing = applyUpdate(req);
        publishNoticeEntity(existing);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void publish(Long id) {
        SysNotice notice = requireNoticeForUpdate(id);
        publishNoticeEntity(notice);
    }

    private SysNotice applyUpdate(NoticeSaveReq req) {
        if (req.getId() == null) {
            throw new BadRequestException("修改通知公告必须指定 ID");
        }
        SysNotice existing = requireNoticeForUpdate(req.getId());
        if (STATUS_PUBLISHED.equals(existing.getStatus())) {
            throw new BadRequestException("已发布的通知请先撤回后再修改");
        }
        applyAndValidateSaveReq(existing, req);
        sysNoticeMapper.updateById(existing);
        return existing;
    }

    private void publishNoticeEntity(SysNotice notice) {
        if (STATUS_PUBLISHED.equals(notice.getStatus())) {
            throw new BadRequestException("该通知公告已发布，请勿重复发布");
        }
        // 每次发布建立独立的接收与已读记录，前一轮记录仍可在管理端查阅。
        int publishVersion = notice.getPublishVersion() + 1;
        List<Long> targetUserIds = Collections.emptyList();
        if (TARGET_USER.equals(notice.getTargetType())) {
            targetUserIds = resolveValidUserIdsForPublish(parseTargetUserIds(notice.getTargetUserIds()));
            notice.setTargetUserIds(joinUserIds(targetUserIds));
            sysNoticeUserMapper.insertIgnoreBatch(notice.getId(), publishVersion, targetUserIds);
        }
        Timestamp now = new Timestamp(System.currentTimeMillis());
        notice.setPublishVersion(publishVersion);
        notice.setStatus(STATUS_PUBLISHED);
        notice.setPublishTime(now);
        notice.setRevokeTime(null);
        sysNoticeMapper.updateById(notice);

        final SysNotice snapshot = copyForPush(notice);
        final List<Long> pushTargetIds = new ArrayList<>(targetUserIds);
        runAfterCommit(() -> pushSocketEvent("PUBLISH", snapshot, pushTargetIds));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void revoke(Long id) {
        SysNotice notice = requireNoticeForUpdate(id);
        if (!STATUS_PUBLISHED.equals(notice.getStatus())) {
            throw new BadRequestException("仅已发布状态的通知公告允许撤回");
        }
        Timestamp now = new Timestamp(System.currentTimeMillis());
        notice.setStatus(STATUS_REVOKED);
        notice.setRevokeTime(now);
        sysNoticeMapper.updateById(notice);

        final SysNotice snapshot = copyForPush(notice);
        final List<Long> pushTargetIds = parseTargetUserIds(notice.getTargetUserIds());
        runAfterCommit(() -> pushSocketEvent("REVOKE", snapshot, pushTargetIds));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Set<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        List<SysNotice> targets = sysNoticeMapper.findAllForUpdate(ids);
        if (targets == null || targets.isEmpty()) {
            return;
        }
        for (SysNotice target : targets) {
            if (STATUS_PUBLISHED.equals(target.getStatus())) {
                throw new BadRequestException("已发布的通知请先撤回后再删除");
            }
        }
        sysNoticeUserMapper.deleteByNoticeIds(ids);
        sysNoticeMapper.deleteBatchIds(ids);
    }

    @Override
    public PageResult<UserNoticeVo> queryMine(UserNoticeQueryCriteria criteria, Page<UserNoticeVo> page) {
        Long userId = SecurityUtils.getCurrentUserId();
        return PageUtil.toPage(sysNoticeMapper.queryMine(userId, criteria, page));
    }

    @Override
    public long countUnread() {
        Long userId = SecurityUtils.getCurrentUserId();
        return sysNoticeMapper.countUnread(userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserNoticeVo getMineDetail(Long id) {
        Long userId = SecurityUtils.getCurrentUserId();
        UserNoticeVo detail = sysNoticeMapper.findMineById(id, userId);
        if (detail == null) {
            throw new BadRequestException("通知不存在或无权查看");
        }
        if (!Boolean.TRUE.equals(detail.getRead())) {
            sysNoticeUserMapper.upsertRead(id, userId, detail.getPublishVersion());
            detail.setRead(Boolean.TRUE);
            if (detail.getReadTime() == null) {
                detail.setReadTime(new Timestamp(System.currentTimeMillis()));
            }
        }
        return detail;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markRead(Long id) {
        Long userId = SecurityUtils.getCurrentUserId();
        UserNoticeVo detail = sysNoticeMapper.findMineById(id, userId);
        if (detail == null) {
            throw new BadRequestException("通知不存在或无权查看");
        }
        sysNoticeUserMapper.upsertRead(id, userId, detail.getPublishVersion());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markAllRead() {
        Long userId = SecurityUtils.getCurrentUserId();
        sysNoticeUserMapper.markExistingReadByUser(userId);
        sysNoticeUserMapper.insertUnreadAllNoticesByUser(userId);
    }

    private SysNotice requireNotice(Long id) {
        if (id == null) {
            throw new BadRequestException("通知 ID 不能为空");
        }
        SysNotice notice = sysNoticeMapper.selectById(id);
        if (notice == null) {
            throw new BadRequestException("通知公告不存在");
        }
        return notice;
    }

    /** 在同一事务内锁定公告，避免并发发布、撤回或编辑使用同一个旧状态。 */
    private SysNotice requireNoticeForUpdate(Long id) {
        if (id == null) {
            throw new BadRequestException("通知 ID 不能为空");
        }
        SysNotice notice = sysNoticeMapper.findForUpdate(id);
        if (notice == null) {
            throw new BadRequestException("通知公告不存在");
        }
        return notice;
    }

    private void applyAndValidateSaveReq(SysNotice notice, NoticeSaveReq req) {
        String title = req.getTitle() == null ? null : req.getTitle().trim();
        String content = sanitizeHtml(req.getContent());
        String type = req.getType() == null ? null : req.getType().trim();
        String level = req.getLevel() == null ? null : req.getLevel().trim();
        String targetType = req.getTargetType() == null ? null : req.getTargetType().trim();

        if (StringUtils.isBlank(title)) {
            throw new BadRequestException("通知标题不能为空");
        }
        if (!hasEffectiveContent(content)) {
            throw new BadRequestException("通知内容不能为空");
        }
        if (content.length() > MAX_CONTENT_LENGTH) {
            throw new BadRequestException("通知内容不能超过 50000 个字符");
        }
        if (!ALLOWED_TYPES.contains(type)) {
            throw new BadRequestException("无效的通知类型");
        }
        if (!ALLOWED_LEVELS.contains(level)) {
            throw new BadRequestException("无效的通知级别");
        }
        if (!ALLOWED_TARGETS.contains(targetType)) {
            throw new BadRequestException("无效的推送范围");
        }

        String serializedUserIds = null;
        if (TARGET_USER.equals(targetType)) {
            List<Long> validUserIds = resolveValidUserIdsForSave(req.getTargetUserIds());
            serializedUserIds = joinUserIds(validUserIds);
            if (serializedUserIds.length() > 2000) {
                throw new BadRequestException("指定接收人数过多，请缩减接收人数量");
            }
        }

        notice.setTitle(title);
        notice.setType(type);
        notice.setLevel(level);
        notice.setContent(content);
        notice.setTargetType(targetType);
        notice.setTargetUserIds(serializedUserIds);
    }

    private List<Long> resolveValidUserIdsForSave(List<Long> rawUserIds) {
        List<Long> deduped = dedupeIds(rawUserIds);
        if (deduped.isEmpty()) {
            throw new BadRequestException("推送范围为指定用户时，请至少选择一位接收用户");
        }
        List<NoticeUserOptionVo> enabledUsers = sysNoticeMapper.findEnabledUsersByIds(deduped);
        if (enabledUsers == null || enabledUsers.size() != deduped.size()) {
            throw new BadRequestException("存在无效或已禁用的接收用户，请重新选择");
        }
        return deduped;
    }

    private List<Long> resolveValidUserIdsForPublish(List<Long> rawUserIds) {
        List<Long> deduped = dedupeIds(rawUserIds);
        if (deduped.isEmpty()) {
            throw new BadRequestException("该定向通知未配置接收用户，无法发布");
        }
        List<NoticeUserOptionVo> enabledUsers = sysNoticeMapper.findEnabledUsersByIds(deduped);
        if (enabledUsers == null || enabledUsers.isEmpty()) {
            throw new BadRequestException("指定的接收用户均已禁用或不存在，无法发布");
        }
        List<Long> validIds = new ArrayList<>(enabledUsers.size());
        for (NoticeUserOptionVo user : enabledUsers) {
            if (user != null && user.getId() != null) {
                validIds.add(user.getId());
            }
        }
        return validIds;
    }

    private void enrichAdminSummaries(List<SysNotice> records) {
        if (records == null || records.isEmpty()) {
            return;
        }
        List<Long> noticeIds = new ArrayList<>(records.size());
        for (SysNotice item : records) {
            if (item != null && item.getId() != null) {
                noticeIds.add(item.getId());
            }
        }
        Map<Long, Integer> readCountMap = new HashMap<>();
        if (!noticeIds.isEmpty()) {
            List<Map<String, Object>> stats = sysNoticeUserMapper.countReadByNoticeIds(noticeIds);
            if (stats != null) {
                for (Map<String, Object> row : stats) {
                    Object idObj = row.get("noticeId");
                    Object cntObj = row.get("readCount");
                    if (idObj instanceof Number && cntObj instanceof Number) {
                        readCountMap.put(((Number) idObj).longValue(), ((Number) cntObj).intValue());
                    }
                }
            }
        }
        for (SysNotice item : records) {
            if (item == null) {
                continue;
            }
            Integer count = readCountMap.get(item.getId());
            item.setReadCount(count == null ? 0 : count);
            List<Long> userIds = parseTargetUserIds(item.getTargetUserIds());
            item.setTargetUserIdList(userIds);
            item.setTargetCount(TARGET_USER.equals(item.getTargetType()) ? userIds.size() : null);
        }
    }

    private List<Long> parseTargetUserIds(String raw) {
        if (StringUtils.isBlank(raw)) {
            return Collections.emptyList();
        }
        String[] parts = raw.split(",");
        Set<Long> set = new LinkedHashSet<>();
        for (String part : parts) {
            if (StringUtils.isBlank(part)) {
                continue;
            }
            try {
                set.add(Long.valueOf(part.trim()));
            } catch (NumberFormatException ignored) {
                // 忽略异常历史格式碎片
            }
        }
        return new ArrayList<>(set);
    }

    private List<Long> dedupeIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return Collections.emptyList();
        }
        Set<Long> set = new LinkedHashSet<>();
        for (Long id : ids) {
            if (id != null && id > 0) {
                set.add(id);
            }
        }
        return new ArrayList<>(set);
    }

    private String joinUserIds(List<Long> ids) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(ids.get(i));
        }
        return sb.toString();
    }

    private SysNotice copyForPush(SysNotice source) {
        SysNotice copy = new SysNotice();
        copy.setId(source.getId());
        copy.setTitle(source.getTitle());
        copy.setType(source.getType());
        copy.setLevel(source.getLevel());
        copy.setContent(source.getContent());
        copy.setTargetType(source.getTargetType());
        copy.setPublishTime(source.getPublishTime());
        return copy;
    }

    private void pushSocketEvent(String action, SysNotice notice, List<Long> targetUserIds) {
        Map<String, Object> payload = new HashMap<>(8);
        payload.put("action", action);
        payload.put("id", notice.getId());
        payload.put("title", notice.getTitle());
        payload.put("type", notice.getType());
        payload.put("level", notice.getLevel());
        payload.put("summary", summarize(notice.getContent()));
        if (notice.getPublishTime() != null) {
            payload.put("publishTime", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(notice.getPublishTime()));
        }
        SocketMsg msg = new SocketMsg(notice.getTitle(), MsgType.NOTICE, payload);
        if (TARGET_ALL.equals(notice.getTargetType())) {
            WebSocketServer.sendToAll(msg);
        } else {
            WebSocketServer.sendToUserIds(msg, targetUserIds);
        }
    }

    private String summarize(String content) {
        if (StringUtils.isBlank(content)) {
            return "";
        }
        String plainText = extractPlainText(content);
        if (StringUtils.isBlank(plainText)) {
            return containsImageTag(content) ? "[图片通知]" : "";
        }
        String normalized = plainText.replace('\r', ' ').replace('\n', ' ').replaceAll("\\s+", " ").trim();
        if (normalized.length() <= 80) {
            return normalized;
        }
        return normalized.substring(0, 80) + "...";
    }

    private String sanitizeHtml(String rawHtml) {
        if (rawHtml == null) {
            return null;
        }
        String cleaned = DANGEROUS_BLOCK_PATTERN.matcher(rawHtml).replaceAll("");
        cleaned = DANGEROUS_SELF_CLOSING_PATTERN.matcher(cleaned).replaceAll("");
        cleaned = INLINE_EVENT_QUOTED_PATTERN.matcher(cleaned).replaceAll("");
        cleaned = INLINE_EVENT_UNQUOTED_PATTERN.matcher(cleaned).replaceAll("");
        cleaned = DANGEROUS_URI_PATTERN.matcher(cleaned).replaceAll("#");
        return cleaned.trim();
    }

    private boolean hasEffectiveContent(String html) {
        if (StringUtils.isBlank(html)) {
            return false;
        }
        return StringUtils.isNotBlank(extractPlainText(html)) || containsImageTag(html);
    }

    private String extractPlainText(String html) {
        String stripped = HtmlUtil.cleanHtmlTag(html);
        if (stripped == null) {
            return "";
        }
        return HtmlUtil.unescape(stripped).replace('\u00A0', ' ').trim();
    }

    private boolean containsImageTag(String html) {
        return html != null && html.toLowerCase(Locale.ROOT).contains("<img");
    }

    private void runAfterCommit(Runnable action) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    action.run();
                }
            });
        } else {
            action.run();
        }
    }
}

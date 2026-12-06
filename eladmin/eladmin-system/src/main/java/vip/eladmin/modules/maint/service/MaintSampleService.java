package vip.eladmin.modules.maint.service;

import com.alibaba.fastjson2.JSON;
import lombok.RequiredArgsConstructor;
import vip.eladmin.exception.BadRequestException;
import vip.eladmin.modules.maint.service.dto.MaintSample;
import vip.eladmin.modules.security.config.SecurityProperties;
import vip.eladmin.modules.security.security.TokenProvider;
import vip.eladmin.utils.PageResult;
import vip.eladmin.utils.PageUtil;
import vip.eladmin.utils.SecurityUtils;
import vip.eladmin.utils.StringUtils;
import org.springframework.data.domain.Pageable;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class MaintSampleService {

    private static final int MAX_SAMPLES = 50;
    private static final DefaultRedisScript<Long> SAVE_SAMPLE = new DefaultRedisScript<>(
            "local id, payload, create, limit, ttl = unpack(ARGV)\n"
                    + "local exists = redis.call('HEXISTS', KEYS[1], id)\n"
                    + "if create == 'true' then\n"
                    + "  if exists == 1 then return 0 end\n"
                    + "  if redis.call('HLEN', KEYS[1]) >= tonumber(limit) then return -1 end\n"
                    + "elseif exists == 0 then return 0 end\n"
                    + "redis.call('HSET', KEYS[1], id, payload)\n"
                    + "redis.call('PEXPIRE', KEYS[1], ttl)\n"
                    + "return 1",
            Long.class);

    private final StringRedisTemplate redis;
    private final TokenProvider tokenProvider;
    private final SecurityProperties securityProperties;

    public PageResult<MaintSample> query(String type, String name, Pageable pageable) {
        List<MaintSample> samples = redis.<String, String>opsForHash().values(sessionKey(type)).stream()
                .map(value -> JSON.parseObject(value, MaintSample.class))
                .filter(sample -> StringUtils.isBlank(name) || StringUtils.containsIgnoreCase(sample.getName(), name))
                .sorted(Comparator.comparing(MaintSample::getName).thenComparing(MaintSample::getId))
                .collect(Collectors.toList());
        int pageIndex = pageable.getPageNumber() - 1;
        return PageUtil.toPage(PageUtil.paging(pageIndex, pageable.getPageSize(), samples), samples.size());
    }

    public void save(String type, MaintSample sample, boolean create) {
        String key = sessionKey(type);
        if (create) {
            sample.setId(UUID.randomUUID().toString());
        } else if (StringUtils.isBlank(sample.getId())) {
            throw new BadRequestException("请选择要修改的样例");
        }
        if ("database".equals(type)) {
            sample.setPort(null);
        } else if (sample.getPort() == null) {
            throw new BadRequestException("请输入端口");
        }
        if ("app".equals(type)) {
            sample.setAccount(null);
        } else if (StringUtils.isBlank(sample.getAccount())) {
            throw new BadRequestException("请输入样例账号");
        } else {
            sample.setAccount(sample.getAccount().trim());
        }
        sample.setName(sample.getName().trim());
        sample.setLocation(sample.getLocation().trim());

        // 存在性和数量检查与写入一起执行，删除或过期后的样例无法被修改请求重新创建。
        Long result = redis.execute(SAVE_SAMPLE, Collections.singletonList(key), sample.getId(),
                JSON.toJSONString(sample), Boolean.toString(create), Integer.toString(MAX_SAMPLES),
                securityProperties.getTokenValidityInSeconds().toString());
        if (Long.valueOf(-1).equals(result)) {
            throw new BadRequestException("每类样例最多保存 " + MAX_SAMPLES + " 条");
        }
        if (Long.valueOf(0).equals(result)) {
            if (create) {
                throw new BadRequestException(HttpStatus.CONFLICT, "样例已存在，请重试");
            }
            throw new BadRequestException(HttpStatus.NOT_FOUND, "样例不存在或已过期");
        }
        if (!Long.valueOf(1).equals(result)) {
            throw new BadRequestException(HttpStatus.SERVICE_UNAVAILABLE, "保存样例失败，请稍后重试");
        }
    }

    public void delete(String type, String id) {
        Long deleted = redis.opsForHash().delete(sessionKey(type), id);
        if (deleted == null) {
            throw new BadRequestException(HttpStatus.SERVICE_UNAVAILABLE, "删除样例失败，请稍后重试");
        }
        if (deleted == 0) {
            throw new BadRequestException(HttpStatus.NOT_FOUND, "样例不存在或已过期");
        }
    }

    private String sessionKey(String type) {
        if (!"app".equals(type) && !"serverDeploy".equals(type) && !"database".equals(type)) {
            throw new BadRequestException("不支持的运维样例类型");
        }
        return "demo:maint:samples:" + type + ":" + tokenProvider.getSessionId(SecurityUtils.getToken());
    }
}

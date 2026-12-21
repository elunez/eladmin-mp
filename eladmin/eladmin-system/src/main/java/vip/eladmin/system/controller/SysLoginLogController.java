package vip.eladmin.system.controller;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import vip.eladmin.common.annotation.Log;
import vip.eladmin.common.model.PageResult;
import vip.eladmin.common.utils.SecurityUtils;
import vip.eladmin.system.model.entity.SysLoginLog;
import vip.eladmin.system.model.query.SysLoginLogQueryCriteria;
import vip.eladmin.system.service.SysLoginLogService;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;

/**
 * 系统登录日志控制器
 */
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/login-logs")
@Tag(name = "系统：登录日志管理")
public class SysLoginLogController {

    private final SysLoginLogService sysLoginLogService;

    @GetMapping
    @Operation(summary = "分页查询登录日志")
    @PreAuthorize("@el.check('loginLog:list')")
    public ResponseEntity<PageResult<SysLoginLog>> queryLoginLog(SysLoginLogQueryCriteria criteria) {
        Page<SysLoginLog> page = new Page<>(criteria.getPage(), criteria.getSize());
        return new ResponseEntity<>(sysLoginLogService.queryAll(criteria, page), HttpStatus.OK);
    }

    @GetMapping(value = "/user")
    @Operation(summary = "查询当前用户登录日志")
    public ResponseEntity<PageResult<SysLoginLog>> queryUserLoginLog(SysLoginLogQueryCriteria criteria) {
        criteria.setBlurry(null);
        criteria.setUsername(SecurityUtils.getCurrentUsername());
        Page<SysLoginLog> page = new Page<>(criteria.getPage(), criteria.getSize());
        return new ResponseEntity<>(sysLoginLogService.queryAllByUser(criteria, page), HttpStatus.OK);
    }

    @Log("导出登录日志")
    @Operation(summary = "导出登录日志")
    @GetMapping(value = "/download")
    @PreAuthorize("@el.check('loginLog:list')")
    public void exportLoginLog(HttpServletResponse response, SysLoginLogQueryCriteria criteria) throws IOException {
        sysLoginLogService.download(sysLoginLogService.queryAll(criteria), response);
    }

    @Log("清空登录日志")
    @Operation(summary = "清空全部登录日志")
    @DeleteMapping(value = "/clear")
    @PreAuthorize("@el.check('loginLog:del')")
    public ResponseEntity<Object> clearLoginLog() {
        sysLoginLogService.clearAll();
        return new ResponseEntity<>(HttpStatus.OK);
    }

    @Log("解锁登录账号")
    @Operation(summary = "解锁被登录失败锁定的账号")
    @DeleteMapping(value = "/unlock")
    @PreAuthorize("@el.check('loginLog:unlock')")
    public ResponseEntity<Object> unlockAccount(@RequestParam("username") String username) {
        sysLoginLogService.unlockAccount(username);
        return new ResponseEntity<>(HttpStatus.OK);
    }
}

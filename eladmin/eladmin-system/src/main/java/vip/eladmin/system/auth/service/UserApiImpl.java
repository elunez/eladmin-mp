package vip.eladmin.system.auth.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import vip.eladmin.common.api.UserApi;
import vip.eladmin.common.model.LoginUser;
import vip.eladmin.system.model.entity.Dept;
import vip.eladmin.system.model.entity.Role;
import vip.eladmin.system.model.entity.User;
import vip.eladmin.system.model.resp.JwtUserDto;
import vip.eladmin.system.service.UserService;

import java.util.Collections;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 用户信息跨模块 SPI 实现
 */
@Service
@RequiredArgsConstructor
public class UserApiImpl implements UserApi {

    private final UserDetailsServiceImpl userDetailsService;
    private final UserService userService;

    @Override
    public LoginUser getByUsername(String username) {
        JwtUserDto jwtUser = userDetailsService.loadUserByUsername(username);
        User user = jwtUser.getUser();
        Set<String> permissions = jwtUser.getRoles();
        Set<String> roles = user.getRoles() == null
                ? Collections.<String>emptySet()
                : user.getRoles().stream().map(Role::getName).collect(Collectors.toSet());
        Dept dept = user.getDept();
        return LoginUser.builder()
                .userId(user.getId())
                .username(user.getUsername())
                .nickName(user.getNickName())
                .deptId(user.getDeptId())
                .deptName(dept == null ? null : dept.getName())
                .isAdmin(Boolean.TRUE.equals(user.getIsAdmin()) || permissions.contains("admin"))
                .roles(roles)
                .permissions(permissions)
                .build();
    }

    @Override
    public LoginUser getById(Long userId) {
        if (userId == null) {
            return null;
        }
        User user = userService.findById(userId);
        if (user == null) {
            return null;
        }
        Dept dept = user.getDept();
        return LoginUser.builder()
                .userId(user.getId())
                .username(user.getUsername())
                .nickName(user.getNickName())
                .deptId(user.getDeptId())
                .deptName(dept == null ? null : dept.getName())
                .isAdmin(Boolean.TRUE.equals(user.getIsAdmin()))
                .roles(Collections.<String>emptySet())
                .permissions(Collections.<String>emptySet())
                .build();
    }
}

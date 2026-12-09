package vip.eladmin.system.auth.service;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import vip.eladmin.common.api.UserApi;
import vip.eladmin.common.constant.ElConstant;
import vip.eladmin.common.model.LoginUser;
import vip.eladmin.common.utils.StringUtils;
import vip.eladmin.system.model.entity.Dept;
import vip.eladmin.system.model.entity.Role;
import vip.eladmin.system.model.entity.User;
import vip.eladmin.system.model.resp.JwtUserDto;
import vip.eladmin.system.service.UserService;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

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
        Set<String> roles = jwtUser.getRoles();
        Set<String> permissions = jwtUser.getPermissions();
        Dept dept = user.getDept();
        return LoginUser.builder()
                .userId(user.getId())
                .username(user.getUsername())
                .nickName(user.getNickName())
                .deptId(user.getDeptId())
                .deptName(dept == null ? null : dept.getName())
                .isAdmin(jwtUser.isSuperAdmin())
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
        Set<String> roles = new LinkedHashSet<>();
        if (user.getRoles() != null) {
            for (Role role : user.getRoles()) {
                if (role != null && StringUtils.isNotBlank(role.getCode())) {
                    roles.add(role.getCode());
                }
            }
        }
        Dept dept = user.getDept();
        return LoginUser.builder()
                .userId(user.getId())
                .username(user.getUsername())
                .nickName(user.getNickName())
                .deptId(user.getDeptId())
                .deptName(dept == null ? null : dept.getName())
                .isAdmin(roles.contains(ElConstant.SUPER_ADMIN_ROLE))
                .roles(roles)
                .permissions(Collections.<String>emptySet())
                .build();
    }
}

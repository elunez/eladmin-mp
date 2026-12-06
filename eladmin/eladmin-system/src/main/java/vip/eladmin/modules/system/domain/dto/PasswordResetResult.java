package vip.eladmin.modules.system.domain.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class PasswordResetResult {
    private final String username;
    private final String password;
}

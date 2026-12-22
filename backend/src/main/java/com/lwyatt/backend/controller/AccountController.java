package com.lwyatt.backend.controller;

import com.lwyatt.backend.mapper.AccountMapper.Profile;
import com.lwyatt.backend.service.AccountService;
import com.lwyatt.backend.service.RegistrationCodes;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** 处理注册、当前账号查询和普通用户自助改密。 */
@RestController
public class AccountController {
    private final AccountService accounts;
    private final RegistrationCodes codes;

    public AccountController(AccountService accounts, RegistrationCodes codes) {
        this.accounts = accounts;
        this.codes = codes;
    }

    /** 演示环境直接回传验证码供前端自动填写，不验证手机号归属。 */
    @PostMapping("/api/register/code")
    public ResponseEntity<Map<String, String>> sendCode(@RequestParam(defaultValue = "") String phone) {
        if (!RegistrationCodes.validPhone(phone)) return ResponseEntity.badRequest().build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("code", codes.issue(phone)));
    }

    /**
     * 校验注册表单，符合要求时创建账号。
     * @param username 6 至 16 位可见 ASCII 字符组成的用户名
     * @param password 长度为 8 至 16 个字符的密码
     * @param phone 接收验证码的手机号
     * @param code 六位注册验证码
     * @return 创建成功返回 201，格式错误返回 400，用户名已被占用返回 409，验证码无效返回 422
     */
    @PostMapping("/api/register")
    public ResponseEntity<Void> register(@RequestParam(defaultValue = "") String username,
                                         @RequestParam(defaultValue = "") String password,
                                         @RequestParam(defaultValue = "") String phone,
                                         @RequestParam(defaultValue = "") String code) {
        // ASCII 中从 ! 到 ~ 的范围包含英文字母、数字和可见半角符号。
        if (!username.matches("[!-~]{6,16}") || !AccountService.validPassword(password)
                || !RegistrationCodes.validPhone(phone)) {
            return ResponseEntity.badRequest().build();
        }
        if (AccountService.ROOT.equalsIgnoreCase(username)) return ResponseEntity.status(HttpStatus.CONFLICT).build();
        if (!codes.consume(phone, code)) return ResponseEntity.unprocessableContent().build();
        try {
            accounts.register(username, password, phone);
            return ResponseEntity.status(HttpStatus.CREATED).build();
        } catch (DuplicateKeyException duplicateUsername) {
            // 由用户名唯一索引裁决，同时注册同一账号也只会成功一次。
            return ResponseEntity.status(HttpStatus.CONFLICT).build();
        }
    }

    /** 账号设置根据已登录账号的角色展示可用操作。 */
    @GetMapping("/api/me")
    public Map<String, String> currentAccount(@RequestAttribute Profile actor) {
        return Map.of("username", actor.username(), "role", actor.role());
    }

    public record PasswordChange(String currentPassword, String newPassword) {}

    @PostMapping("/api/me/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@RequestAttribute Profile actor, @RequestBody PasswordChange body) {
        accounts.changePassword(actor, body.currentPassword(), body.newPassword());
    }
}

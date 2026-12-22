package com.lwyatt.backend.service;

import com.lwyatt.backend.mapper.AccountMapper;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.util.Base64;

@Service
public class EmployeeAccounts {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final AccountMapper accounts;
    private final PasswordEncoder encoder;

    public EmployeeAccounts(AccountMapper accounts, PasswordEncoder encoder) {
        this.accounts = accounts;
        this.encoder = encoder;
    }

    public void create(String username, String password, String displayName) {
        if (username == null || !username.matches("[!-~]{6,16}") || AccountService.ROOT.equalsIgnoreCase(username)
                || (displayName != null && displayName.length() > 64)) throw invalid();
        try {
            accounts.insertStocker(username, encodePassword(password),
                    displayName == null ? null : displayName.strip());
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "用户名已被使用");
        }
    }

    public String reset(long id, String supplied) {
        String password = supplied;
        if (password == null) {
            byte[] bytes = new byte[12]; // 12 个随机字节编码为 16 个字符。
            RANDOM.nextBytes(bytes);
            password = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        }
        if (accounts.reset(id, encodePassword(password)) == 0) throw unavailable();
        return supplied == null ? password : null;
    }

    public void disable(long id) {
        if (accounts.disable(id) == 0) throw unavailable();
    }

    private String encodePassword(String password) {
        if (!AccountService.validPassword(password)) throw invalid();
        return encoder.encode(password);
    }

    private static ResponseStatusException invalid() { return new ResponseStatusException(HttpStatus.BAD_REQUEST, "账号或密码格式不正确"); }
    private static ResponseStatusException unavailable() { return new ResponseStatusException(HttpStatus.NOT_FOUND, "未找到可操作的补货员"); }
}

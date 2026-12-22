package com.lwyatt.backend.service;

import com.lwyatt.backend.mapper.AccountMapper;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.*;
import org.springframework.stereotype.Service;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;
import java.util.List;
import java.util.Set;

@Service
public class AccountService implements UserDetailsService {
    public static final String ROOT = "root923";
    private final AccountMapper accounts;
    private final PasswordEncoder encoder;

    public AccountService(AccountMapper accounts, PasswordEncoder encoder) {
        this.accounts = accounts;
        this.encoder = encoder;
    }

    public void register(String username, String password, String phone) {
        accounts.insert(username, encoder.encode(password), phone);
    }

    public static boolean validPassword(String password) {
        if (password == null) return false;
        int length = password.codePointCount(0, password.length());
        return length >= 8 && length <= 16;
    }

    public void changePassword(AccountMapper.Profile actor, String currentPassword, String newPassword) {
        if (!"customer".equals(actor.role())) throw new ResponseStatusException(HttpStatus.FORBIDDEN);
        if (currentPassword == null || currentPassword.isEmpty() || !validPassword(newPassword)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var account = accounts.login(actor.username());
        if (account == null || account.id() != actor.id() || account.sessionVersion() != actor.sessionVersion()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
        if (!encoder.matches(currentPassword, account.hash())) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, "当前密码不正确");
        }
        if (accounts.changeCustomerPassword(actor, encoder.encode(newPassword)) == 0) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED);
        }
    }

    public static final class SessionAccount extends User {
        private static final long serialVersionUID = 1L;
        public final long accountId;
        public final long version;

        SessionAccount(AccountMapper.Login row) {
            super(row.username(), row.hash(), row.enabled(), true, true, true,
                    List.of(new SimpleGrantedAuthority("ROLE_" + row.role())));
            this.accountId = row.id();
            this.version = row.sessionVersion();
        }
    }

    @Override
    public UserDetails loadUserByUsername(String username) {
        var row = accounts.login(username);
        if (row == null || !Set.of("customer","stocker","admin").contains(row.role())) {
            throw new UsernameNotFoundException("账号或密码错误");
        }
        return new SessionAccount(row);
    }
}

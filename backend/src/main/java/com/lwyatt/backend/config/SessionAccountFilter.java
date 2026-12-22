package com.lwyatt.backend.config;

import com.lwyatt.backend.mapper.AccountMapper;
import com.lwyatt.backend.service.AccountService.SessionAccount;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;

/** 在使用 Redis 会话授权前，核对数据库中的身份与凭据版本。 */
final class SessionAccountFilter extends OncePerRequestFilter {
    private final AccountMapper accounts;
    SessionAccountFilter(AccountMapper accounts) { this.accounts = accounts; }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.isAuthenticated()) {
            var account = accounts.profile(auth.getName());
            boolean current = account != null && account.enabled();
            if (current && auth.getPrincipal() instanceof SessionAccount principal) {
                current = account.id() == principal.accountId && account.sessionVersion() == principal.version
                        && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_" + account.role()));
            } else if (current) {
                // 升级前的普通用户会话沿用原权限。员工必须重新登录。
                current = "customer".equals(account.role()) && account.sessionVersion() == 0;
            }
            if (!current) {
                SecurityContextHolder.clearContext();
                var session = request.getSession(false);
                if (session != null) session.invalidate();
                response.setStatus(401);
                return;
            }
            request.setAttribute("actor", account);
        }
        chain.doFilter(request, response);
    }
}

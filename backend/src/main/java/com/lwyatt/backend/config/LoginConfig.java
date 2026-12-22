package com.lwyatt.backend.config;

import com.lwyatt.backend.mapper.AccountMapper;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.web.authentication.AnonymousAuthenticationFilter;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

import java.util.Set;

/** 配置账号密码校验、登录会话和接口访问权限。Spring 在启动时注册这里声明的 Bean。 */
@Configuration
@EnableMethodSecurity
public class LoginConfig {
    /**
     * 提供注册和登录共用的密码编码器。注册时生成带盐的哈希，登录时用它核对用户输入的密码。
     * @return Spring Security 根据哈希前缀选择算法的编码器
     */
    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    /**
     * 配置请求到达控制器前的登录检查。访客可浏览商品列表、搜索结果、详情和图片，访问收藏、购物袋和个人资料需要有效会话。
     * 登录和退出请求也由这条过滤器链处理。
     * @param http Spring 提供的 HTTP 安全配置构建器
     * @return 应用于后端请求的安全过滤器链
     * @throws Exception 无法构建过滤器链时抛出
     */
    @Bean
    SecurityFilterChain security(HttpSecurity http, AccountMapper accounts) throws Exception {
        // 当前前端主动设置会话请求头，所以这里关闭 CSRF 校验。如果以后改用 Cookie 登录，应重新评估。
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .addFilterBefore(new SessionAccountFilter(accounts), AnonymousAuthenticationFilter.class)
                // uni-app 自己决定登录后显示哪个页面，因此无需保存登录前访问的地址。
                .requestCache(RequestCacheConfigurer::disable)
                // 商品列表和图片允许公开访问，单段商品路径同时覆盖 search 和商品 ID。
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/api/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/register", "/api/register/code", "/api/payments/callback").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/products", "/api/products/{id}", "/media/products/**").permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/media/products/**").permitAll()
                        .requestMatchers("/api/console/**").hasAnyRole("admin", "stocker")
                        .anyRequest().authenticated())
                // 没有有效会话却访问受保护接口时，直接给前端返回 401。
                .exceptionHandling(errors -> errors.authenticationEntryPoint(
                        (request, response, failure) -> response.setStatus(401)))
                // POST /api/login 由登录过滤器接收。它从表单读取 username 和 password，交给认证管理器。
                // DaoAuthenticationProvider 调用 AccountService 按用户名查出数据库中的密码哈希，
                // 再调用 PasswordEncoder.matches(表单密码, 数据库哈希)。这一步在进入 Controller 前完成。
                .formLogin(form -> form.loginProcessingUrl("/api/login")
                        // 密码正确后按登录入口校验角色，商城使用默认入口。
                        .successHandler((request, response, auth) -> {
                            var allowedRoles = "staff".equals(request.getParameter("entry"))
                                    ? Set.of("ROLE_admin", "ROLE_stocker") : Set.of("ROLE_customer");
                            if (auth.getAuthorities().stream().noneMatch(a -> allowedRoles.contains(a.getAuthority()))) {
                                SecurityContextHolder.clearContext();
                                request.getSession().invalidate();
                                response.setStatus(403);
                            } else response.setStatus(204);
                        })
                        .failureHandler((request, response, failure) -> response.setStatus(401)))
                // POST /api/logout 触发退出，旧会话随之失效，成功后返回 204。
                .logout(logout -> logout.logoutRequestMatcher(
                        org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher
                                .withDefaults().matcher(HttpMethod.POST, "/api/logout"))
                        .logoutSuccessHandler((request, response, auth) -> response.setStatus(204)))
                .build();
    }

}

package com.stockflow.stockflow._core.config;

import com.stockflow.stockflow._core.error.ApiResponse;
import com.stockflow.stockflow._core.error.ErrorCode;
import com.stockflow.stockflow.account.security.AccessTokens;
import com.stockflow.stockflow.account.security.AccountPrincipal;
import com.stockflow.stockflow.account.security.LoginSessions;
import com.stockflow.stockflow.account.security.social.SocialLoginConfiguration.SocialSecurity;
import org.springframework.beans.factory.ObjectProvider;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.OrRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

/** 컨트롤러가 실행되기 전에 JWT로 API 요청을 인증하고 인증 실패를 공통 응답으로 반환한다. */
@Configuration(proxyBeanMethods = false)
public class SecurityConfiguration {
    private static final List<String> PUBLIC_AUTH_PATHS = List.of(
            "/api/auth/owners/email-verifications", "/api/auth/owners/email-verifications/*/confirm",
            "/api/auth/owners/signup", "/api/auth/owners/login", "/api/auth/staff/login",
            "/api/auth/refresh", "/api/auth/logout", "/api/auth/social/*/start",
            "/api/auth/social/*/callback", "/api/auth/social/complete");
    private static final RequestMatcher PUBLIC_AUTH = new OrRequestMatcher(PUBLIC_AUTH_PATHS.stream()
            .map(path -> (RequestMatcher) PathPatternRequestMatcher.withDefaults().matcher(path))
            .toList());

    @Bean
    SecurityFilterChain apiSecurity(HttpSecurity http, AccessTokens tokens, LoginSessions sessions, ObjectMapper mapper,
            ObjectProvider<SocialSecurity> social)
            throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(configurer -> configurer.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(registry -> registry
                        .requestMatchers(PUBLIC_AUTH_PATHS.toArray(String[]::new)).permitAll()
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().permitAll())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, error) -> write(response, mapper, ErrorCode.UNAUTHENTICATED))
                        .accessDeniedHandler((request, response, error) -> write(response, mapper, ErrorCode.ACCESS_DENIED)))
                .addFilterBefore(new AccessFilter(tokens, sessions, mapper), UsernamePasswordAuthenticationFilter.class);
        SocialSecurity configuration = social.getIfAvailable();
        if (configuration != null) configuration.configure(http);
        return http.build();
    }

    private static void write(HttpServletResponse response, ObjectMapper mapper, ErrorCode code) throws IOException {
        response.setStatus(code.status());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        mapper.writeValue(response.getOutputStream(), ApiResponse.failure(code, List.of()));
    }

    private static final class AccessFilter extends OncePerRequestFilter {
        private final AccessTokens tokens;
        private final LoginSessions sessions;
        private final ObjectMapper mapper;

        private AccessFilter(AccessTokens tokens, LoginSessions sessions, ObjectMapper mapper) {
            this.tokens = tokens;
            this.sessions = sessions;
            this.mapper = mapper;
        }

        @Override
        protected boolean shouldNotFilter(HttpServletRequest request) {
            String path = apiPath(request);
            return !path.startsWith("/api/") || PUBLIC_AUTH.matches(request);
        }

        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
            if (authorization == null) {
                chain.doFilter(request, response);
                return;
            }
            if (!authorization.startsWith("Bearer ") || authorization.length() > 4096) {
                write(response, mapper, ErrorCode.UNAUTHENTICATED);
                return;
            }
            try {
                AccountPrincipal principal = tokens.parse(authorization.substring(7));
                String path=apiPath(request);
                boolean automatic = ("GET".equals(request.getMethod())
                        && (path.equals("/api/notifications") || path.matches("/api/translations/[^/]+")))
                        || ("POST".equals(request.getMethod()) && path.equals("/api/translations"));
                if (!sessions.isActive(principal, !automatic)) {
                    write(response, mapper, ErrorCode.UNAUTHENTICATED);
                    return;
                }
                SecurityContextHolder.getContext().setAuthentication(
                        UsernamePasswordAuthenticationToken.authenticated(principal, null,
                                List.of(new SimpleGrantedAuthority("ROLE_" + principal.role()))));
            } catch (JwtException error) {
                write(response, mapper, ErrorCode.UNAUTHENTICATED);
                return;
            } catch (RuntimeException error) {
                LoggerFactory.getLogger(SecurityConfiguration.class)
                        .error("Authentication state unavailable type={}", error.getClass().getSimpleName());
                write(response, mapper, ErrorCode.INTERNAL_ERROR);
                return;
            }
            chain.doFilter(request, response);
        }

        private static String apiPath(HttpServletRequest request) {
            return request.getRequestURI().substring(request.getContextPath().length());
        }
    }
}

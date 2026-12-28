package com.stockflow.stockflow.translation.controller;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/** 오류·인증 실패 응답도 번역 내용과 함께 공유 캐시에 남지 않도록 한다. */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE+10)
public class TranslationCacheControlFilter extends OncePerRequestFilter {
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws IOException,ServletException {
        String path=request.getRequestURI().substring(request.getContextPath().length());
        if(path.equals("/api/translations") || path.startsWith("/api/translations/")) response.setHeader(HttpHeaders.CACHE_CONTROL,"no-store");
        chain.doFilter(request,response);
    }
}

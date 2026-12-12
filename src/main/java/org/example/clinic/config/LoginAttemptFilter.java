package org.example.clinic.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.example.clinic.service.LoginAttemptService;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

public final class LoginAttemptFilter extends OncePerRequestFilter {
    private final LoginAttemptService loginAttemptService;
    private final String failureUrl;

    public LoginAttemptFilter(LoginAttemptService loginAttemptService, String failureUrl) {
        this.loginAttemptService = loginAttemptService;
        this.failureUrl = failureUrl;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        return !"POST".equalsIgnoreCase(request.getMethod()) || !"/login".equals(path);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String submittedEmail = request.getParameter("username");
        String clientIp = request.getRemoteAddr();
        boolean locked = loginAttemptService.isLocked(submittedEmail, clientIp);
        if (locked) {
            response.sendRedirect(request.getContextPath() + failureUrl);
            return;
        }
        filterChain.doFilter(request, response);
    }
}

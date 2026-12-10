package com.example.cases;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class ComplianceWorkAccess implements WebMvcConfigurer {
    private final JdbcTemplate jdbc;
    public ComplianceWorkAccess(JdbcTemplate jdbc) { this.jdbc = jdbc; }
    @Override public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
                if ("GET".equals(request.getMethod()) || "HEAD".equals(request.getMethod()) || "OPTIONS".equals(request.getMethod())) return true;
                var match = java.util.regex.Pattern.compile("^/api/cases/([0-9]+)(?:/.*)?$").matcher(request.getRequestURI().substring(request.getContextPath().length()));
                if (!match.matches()) return true;
                long id;
                try { id = Long.parseLong(match.group(1)); } catch (NumberFormatException e) { response.sendError(400); return false; }
                var auth = SecurityContextHolder.getContext().getAuthentication();
                if (auth == null || !auth.isAuthenticated()) { response.sendError(401); return false; }
                boolean assigned = Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from cases where id = ? and assigned_username = ?)", Boolean.class, id, auth.getName()));
                if (assigned) return true;
                response.sendError(403, "Only the assigned user can change this case.");
                return false;
            }
        }).addPathPatterns("/api/cases/**");
    }
}

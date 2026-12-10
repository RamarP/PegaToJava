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
                boolean inPool = Boolean.TRUE.equals(jdbc.queryForObject("select exists(select 1 from cases where id = ? and workbasket = 'Compliance Approval')", Boolean.class, id));
                if (!inPool) return true;
                var auth = SecurityContextHolder.getContext().getAuthentication();
                var session = request.getSession(false);
                boolean officer = auth != null && auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_COMPLIANCE_OFFICER"));
                if (officer && session != null && Long.valueOf(id).equals(session.getAttribute("complianceNextCase"))) return true;
                response.sendError(403, "Use Get Next Work to act on a case in the Compliance Approval workbasket.");
                return false;
            }
        }).addPathPatterns("/api/cases/**");
    }
}

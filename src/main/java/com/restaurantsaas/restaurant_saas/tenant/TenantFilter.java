package com.restaurantsaas.restaurant_saas.tenant;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;

@Component
public class TenantFilter extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res,
                                    FilterChain chain) throws ServletException, IOException {
        String header = req.getHeader("X-Tenant-ID");
        if (header == null || !header.matches("\\d+")) {
            res.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing or invalid X-Tenant-ID");
            return;
        }
        try {
            TenantContext.set(Long.valueOf(header));
            chain.doFilter(req, res);
        } finally {
            TenantContext.clear();
        }
    }
    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
       return path.startsWith("/swagger-ui")
            || path.startsWith("/v3/api-docs")
            || path.startsWith("/api/auth");

    }
}
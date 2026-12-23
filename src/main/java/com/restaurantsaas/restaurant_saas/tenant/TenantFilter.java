package com.restaurantsaas.restaurant_saas.tenant;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.IOException;

public class TenantFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res,
                                    FilterChain chain) throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            Object claim = jwtAuth.getToken().getClaim("tenantId");
            if (!(claim instanceof Number tenantId)) {
                res.sendError(HttpServletResponse.SC_UNAUTHORIZED, "Token has no tenant");
                return;
            }
            TenantContext.set(tenantId.longValue());
        }
        // no token: continue, and Spring Security's authorization step answers 401
        try {
            chain.doFilter(req, res);
        } finally {
            TenantContext.clear();
        }
    }
}
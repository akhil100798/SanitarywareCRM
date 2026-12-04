package com.sanitaryware.crm.security;

import com.sanitaryware.crm.entity.Store;
import com.sanitaryware.crm.repository.StoreRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Ensures {@link TenantContext} is populated exclusively from verified authentication
 * state (never from untrusted client headers or query parameters) and always cleared on exit.
 */
@Component
public class TenantContextFilter extends OncePerRequestFilter {

    @Autowired(required = false)
    private StoreRepository storeRepository;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        try {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication != null && authentication.isAuthenticated()) {
                Object principal = authentication.getPrincipal();
                if (principal instanceof TenantUserDetails tenantUser && tenantUser.getStoreId() != null) {
                    Long storeId = tenantUser.getStoreId();
                    if (isSuspendedStoreRequest(request, storeId)) {
                        SecurityContextHolder.clearContext();
                        TenantContext.clear();
                        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                        response.setContentType("application/json");
                        response.getWriter().write("{\"status\":403,\"error\":\"Forbidden\",\"message\":\"Store account is suspended\"}");
                        return;
                    }
                    TenantContext.setStoreId(storeId);
                }
            }
            filterChain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }

    private boolean isSuspendedStoreRequest(HttpServletRequest request, Long storeId) {
        if (storeRepository == null || storeId == null) {
            return false;
        }
        String path = request != null ? request.getRequestURI() : null;
        if ("/api/auth/logout".equals(path)) {
            return false;
        }
        return storeRepository.findById(storeId)
                .map(store -> !Boolean.TRUE.equals(store.getIsActive()))
                .orElse(true);
    }
}

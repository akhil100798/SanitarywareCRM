package com.sanitaryware.crm.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import io.jsonwebtoken.JwtException;
import org.springframework.dao.DataAccessException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtTokenProvider jwtTokenProvider;
    private final CustomUserDetailsService userDetailsService;
    private final TokenRevocationService tokenRevocationService;

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        
        final String authHeader = request.getHeader("Authorization");
        final String jwt;
        final String username;

        try {
            if (authHeader == null || !authHeader.startsWith("Bearer ")) {
                filterChain.doFilter(request, response);
                return;
            }

            jwt = authHeader.substring(7).trim();
            if (jwt.isEmpty()) {
                filterChain.doFilter(request, response);
                return;
            }

            try {
                // Reject invalid signatures, blank subject, and expired tokens before querying shared storage.
                username = jwtTokenProvider.extractUsername(jwt);
                if (username == null || username.trim().isEmpty()) {
                    filterChain.doFilter(request, response);
                    return;
                }
                if (tokenRevocationService.isRevoked(jwt)) {
                    logger.debug("Bearer authentication rejected");
                    filterChain.doFilter(request, response);
                    return;
                }

                if (SecurityContextHolder.getContext().getAuthentication() == null) {
                    UserDetails userDetails = userDetailsService.loadUserByUsername(username);
                    Long tokenStoreId = jwtTokenProvider.extractStoreId(jwt);
                    Long resolvedStoreId = resolveVerifiedStoreId(userDetails, tokenStoreId);

                    if (userDetails.isEnabled() && userDetails.isAccountNonLocked()
                            && userDetails.isAccountNonExpired() && userDetails.isCredentialsNonExpired()
                            && jwtTokenProvider.validateToken(jwt, userDetails)
                            && isStoreClaimConsistent(userDetails, tokenStoreId)) {
                        UsernamePasswordAuthenticationToken authToken =
                                new UsernamePasswordAuthenticationToken(
                                        userDetails,
                                        null,
                                        userDetails.getAuthorities()
                                );

                        authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                        SecurityContextHolder.getContext().setAuthentication(authToken);
                        if (resolvedStoreId != null) {
                            TenantContext.setStoreId(resolvedStoreId);
                        }
                    }
                }
            } catch (DataAccessException e) {
                SecurityContextHolder.clearContext();
                TenantContext.clear();
                response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                response.setContentType("application/json");
                response.getWriter().write("{\"message\":\"Authentication temporarily unavailable\"}");
                return;
            } catch (JwtException | AuthenticationException | IllegalArgumentException e) {
                // Token/parser exception messages can contain claims or credentials.
                logger.debug("Bearer authentication rejected");
            }

            filterChain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }

    private Long resolveVerifiedStoreId(UserDetails userDetails, Long tokenStoreId) {
        if (userDetails instanceof TenantUserDetails tenantUser) {
            return tenantUser.getStoreId();
        }
        return tokenStoreId;
    }

    private boolean isStoreClaimConsistent(UserDetails userDetails, Long tokenStoreId) {
        if (userDetails instanceof TenantUserDetails tenantUser) {
            if (tenantUser.getStoreId() == null) {
                return tokenStoreId == null;
            }
            return tokenStoreId == null || tenantUser.getStoreId().equals(tokenStoreId);
        }
        return true;
    }
}

package com.sanitaryware.crm.security;

import com.sanitaryware.crm.config.CacheConfig;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.Collections;

@Service
@RequiredArgsConstructor
public class CustomUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    @Autowired(required = false)
    private CacheManager cacheManager;

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        Cache cache = resolveCache();
        if (cache != null && username != null) {
            TenantUserDetails cached = cache.get(username, TenantUserDetails.class);
            if (cached != null) {
                return copy(cached);
            }
        }

        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("User not found: " + username));

        TenantUserDetails details = new TenantUserDetails(
                user.getUsername(),
                user.getPassword(),
                user.getIsActive(),
                true,
                true,
                true,
                getAuthorities(user),
                user.getStoreId()
        );
        if (cache != null && username != null) {
            cache.put(username, details);
        }
        return copy(details);
    }

    private TenantUserDetails copy(TenantUserDetails source) {
        return new TenantUserDetails(
                source.getUsername(),
                source.getPassword(),
                source.isEnabled(),
                source.isAccountNonExpired(),
                source.isCredentialsNonExpired(),
                source.isAccountNonLocked(),
                source.getAuthorities(),
                source.getStoreId()
        );
    }

    public void evictUser(String username) {
        if (username == null || username.isBlank()) {
            return;
        }
        Cache cache = resolveCache();
        if (cache != null) {
            cache.evictIfPresent(username);
        }
    }

    public void evictAllUsers() {
        Cache cache = resolveCache();
        if (cache != null) {
            cache.clear();
        }
    }

    private Cache resolveCache() {
        return cacheManager != null ? cacheManager.getCache(CacheConfig.USER_DETAILS_CACHE) : null;
    }

    private Collection<? extends GrantedAuthority> getAuthorities(User user) {
        return Collections.singletonList(
                new SimpleGrantedAuthority("ROLE_" + user.getRole().name())
        );
    }
}

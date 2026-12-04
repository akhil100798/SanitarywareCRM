package com.sanitaryware.crm.security;

import org.springframework.security.access.AccessDeniedException;

import java.util.function.Supplier;

/**
 * Thread-local holder for the verified store tenant identifier for the active request or job.
 * Always fail-closed when unset via {@link #requireStoreId()}.
 */
public final class TenantContext {

    private static final ThreadLocal<Long> CURRENT_STORE_ID = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void setStoreId(Long storeId) {
        if (storeId == null) {
            CURRENT_STORE_ID.remove();
        } else {
            CURRENT_STORE_ID.set(storeId);
        }
    }

    public static Long getStoreId() {
        return CURRENT_STORE_ID.get();
    }

    public static Long requireStoreId() {
        Long storeId = CURRENT_STORE_ID.get();
        if (storeId == null) {
            throw new AccessDeniedException("Store tenant context is required for this operation");
        }
        return storeId;
    }

    public static void clear() {
        CURRENT_STORE_ID.remove();
    }

    public static void runWithStore(Long storeId, Runnable action) {
        Long previous = getStoreId();
        try {
            setStoreId(storeId);
            action.run();
        } finally {
            setStoreId(previous);
        }
    }

    public static <T> T callWithStore(Long storeId, Supplier<T> action) {
        Long previous = getStoreId();
        try {
            setStoreId(storeId);
            return action.get();
        } finally {
            setStoreId(previous);
        }
    }
}

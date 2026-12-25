package com.sanitaryware.crm.service;

import com.sanitaryware.crm.entity.Order;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.exception.BusinessValidationException;
import org.springframework.security.access.AccessDeniedException;

import java.math.BigDecimal;
import java.util.EnumSet;
import java.util.Set;

public final class OrderStateValidator {

    private static final Set<Order.OrderStatus> WAREHOUSE_ALLOWED_STATUSES = EnumSet.of(
            Order.OrderStatus.CONFIRMED,
            Order.OrderStatus.PROCESSING,
            Order.OrderStatus.READY_TO_SHIP,
            Order.OrderStatus.SHIPPED,
            Order.OrderStatus.DELIVERED
    );

    private static final Set<Order.OrderStatus> PRE_SHIPPED_STATUSES = EnumSet.of(
            Order.OrderStatus.PENDING,
            Order.OrderStatus.CONFIRMED,
            Order.OrderStatus.PROCESSING,
            Order.OrderStatus.READY_TO_SHIP
    );

    private OrderStateValidator() {}

    public static void validateCreation(Order.OrderStatus initialStatus) {
        if (initialStatus == null) {
            return;
        }
        if (initialStatus == Order.OrderStatus.DELIVERED || initialStatus == Order.OrderStatus.CANCELLED) {
            throw new IllegalArgumentException(
                    "Orders cannot be created directly with status " + initialStatus);
        }
    }

    public static void validateRoleTransition(User actor, Order.OrderStatus targetStatus) {
        if (actor == null || actor.getRole() != User.UserRole.WAREHOUSE || targetStatus == null) {
            return;
        }
        if (!WAREHOUSE_ALLOWED_STATUSES.contains(targetStatus)) {
            throw new AccessDeniedException(
                    "Warehouse staff can only advance order fulfillment statuses and cannot set status to " + targetStatus);
        }
    }

    /**
     * Authoritative transition validator for order state machine.
     * Enforces:
     * 1. CANCELLED is terminal: outbound transitions rejected.
     * 2. DELIVERED is terminal: completed fulfillment cannot be altered/rewritten.
     * 3. Cancellation financial invariant (Policy A):
     *    - UNPAID orders can be cancelled.
     *    - PARTIAL and PAID orders cannot be directly cancelled without refund/reversal.
     */
    public static void validateTransition(
            Order.OrderStatus currentStatus,
            Order.OrderStatus targetStatus,
            Order.PaymentStatus paymentStatus,
            BigDecimal paidAmount
    ) {
        if (targetStatus == null) {
            throw new IllegalArgumentException("Target order status is required");
        }

        if (currentStatus == targetStatus) {
            return;
        }

        if (currentStatus == Order.OrderStatus.CANCELLED) {
            throw new IllegalArgumentException("Cannot change status of a cancelled order");
        }

        if (currentStatus == Order.OrderStatus.DELIVERED) {
            throw new IllegalArgumentException("Cannot change status of a delivered order");
        }

        if (currentStatus == Order.OrderStatus.PENDING && targetStatus == Order.OrderStatus.DELIVERED) {
            throw new IllegalArgumentException("Cannot transition order directly from PENDING to DELIVERED");
        }

        if (currentStatus == Order.OrderStatus.SHIPPED && PRE_SHIPPED_STATUSES.contains(targetStatus)) {
            throw new IllegalArgumentException(
                    "Cannot transition shipped order backward to " + targetStatus);
        }

        if (targetStatus == Order.OrderStatus.CANCELLED) {
            if (paymentStatus == Order.PaymentStatus.PAID) {
                throw new BusinessValidationException(
                        "Cannot cancel a fully paid order. Initiate a refund workflow instead.");
            }
            if (paymentStatus == Order.PaymentStatus.PARTIAL
                    || (paidAmount != null && paidAmount.compareTo(BigDecimal.ZERO) > 0)) {
                throw new BusinessValidationException(
                        "Cannot cancel an order with recorded payments. Refund or void payments first.");
            }
        }
    }
}

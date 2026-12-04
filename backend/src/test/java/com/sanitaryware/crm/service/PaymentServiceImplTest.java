package com.sanitaryware.crm.service;

import com.sanitaryware.crm.dto.PaymentDTO;
import com.sanitaryware.crm.entity.Order;
import com.sanitaryware.crm.entity.Payment;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.repository.OrderRepository;
import com.sanitaryware.crm.repository.PaymentRepository;
import com.sanitaryware.crm.security.TenantContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.context.SecurityContextHolder;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceImplTest {

    @Mock
    private PaymentRepository paymentRepository;

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private AccessControlService accessControlService;

    @Mock
    private AuditService auditService;

    @Mock private FinancialConsistencyService financialConsistency;
    @Mock private PaymentIdempotencyService idempotency;
    @Mock private jakarta.persistence.EntityManager entityManager;

    @InjectMocks
    private PaymentServiceImpl paymentService;

    @BeforeEach
    void setUp() {
        SecurityContextHolder.clearContext();
        TenantContext.setStoreId(1L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    void recordPayment_NegativeAmount_ThrowsException() {
        PaymentDTO payload = paymentPayload("-500.00");
        Order order = orderWithBalance("1000.00");

        when(orderRepository.findByIdAndStoreIdForUpdate(1L, 1L)).thenReturn(Optional.of(order));
        when(accessControlService.currentUser()).thenReturn(new User());

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> paymentService.recordPayment(payload));

        assertEquals("Payment amount must be greater than zero", exception.getMessage());
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void recordPayment_ZeroAmount_ThrowsException() {
        PaymentDTO payload = paymentPayload("0.00");
        Order order = orderWithBalance("1000.00");

        when(orderRepository.findByIdAndStoreIdForUpdate(1L, 1L)).thenReturn(Optional.of(order));
        when(accessControlService.currentUser()).thenReturn(new User());

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> paymentService.recordPayment(payload));

        assertEquals("Payment amount must be greater than zero", exception.getMessage());
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void recordPayment_ExceedsBalance_ThrowsException() {
        PaymentDTO payload = paymentPayload("1500.00");
        Order order = orderWithBalance("1000.00");

        when(orderRepository.findByIdAndStoreIdForUpdate(1L, 1L)).thenReturn(Optional.of(order));
        when(accessControlService.currentUser()).thenReturn(new User());

        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> paymentService.recordPayment(payload));

        assertEquals("Payment amount INR 1500.00 exceeds the balance due INR 1000.00", exception.getMessage());
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void recordPayment_PartialPayment_UpdatesPaidAmountAndPartialStatus() {
        PaymentDTO payload = paymentPayload("400.00");
        Order order = orderWithBalance("1000.00");
        order.setTotal(new BigDecimal("1000.00"));

        when(orderRepository.findByIdAndStoreIdForUpdate(1L, 1L)).thenReturn(Optional.of(order));
        when(accessControlService.currentUser()).thenReturn(new User());
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentDTO result = paymentService.recordPayment(payload);

        assertEquals(0, new BigDecimal("400.00").compareTo(order.getPaidAmount()));
        assertEquals(0, new BigDecimal("600.00").compareTo(order.getBalanceAmount()));
        assertEquals(Order.PaymentStatus.PARTIAL, order.getPaymentStatus());
        verify(orderRepository).save(order);
        verify(paymentRepository).save(any(Payment.class));
    }

    @Test
    void recordPayment_FullPayment_UpdatesPaidAmountAndPaidStatus() {
        PaymentDTO payload = paymentPayload("1000.00");
        Order order = orderWithBalance("1000.00");
        order.setTotal(new BigDecimal("1000.00"));

        when(orderRepository.findByIdAndStoreIdForUpdate(1L, 1L)).thenReturn(Optional.of(order));
        when(accessControlService.currentUser()).thenReturn(new User());
        when(paymentRepository.save(any(Payment.class))).thenAnswer(inv -> inv.getArgument(0));

        PaymentDTO result = paymentService.recordPayment(payload);

        assertEquals(0, new BigDecimal("1000.00").compareTo(order.getPaidAmount()));
        assertEquals(0, BigDecimal.ZERO.compareTo(order.getBalanceAmount()));
        assertEquals(Order.PaymentStatus.PAID, order.getPaymentStatus());
        verify(orderRepository).save(order);
        verify(paymentRepository).save(any(Payment.class));
    }

    @Test
    void deletePayment_DeliveredOrder_ThrowsConflictException() {
        Order order = orderWithBalance("0.00");
        order.setTotal(new BigDecimal("1000.00"));
        order.setPaidAmount(new BigDecimal("1000.00"));
        order.setStatus(Order.OrderStatus.DELIVERED);

        when(paymentRepository.findOrderIdByIdAndStoreId(99L, 1L)).thenReturn(Optional.of(1L));
        when(orderRepository.findByIdAndStoreIdForUpdate(1L, 1L)).thenReturn(Optional.of(order));

        com.sanitaryware.crm.exception.ConflictException ex = assertThrows(
                com.sanitaryware.crm.exception.ConflictException.class,
                () -> paymentService.deletePayment(99L));

        assertEquals("Cannot delete payment for a delivered order", ex.getMessage());
        verify(paymentRepository, never()).delete(any());
        verify(orderRepository, never()).save(any());
    }

    private PaymentDTO paymentPayload(String amount) {
        PaymentDTO payload = new PaymentDTO();
        payload.setOrderId(1L);
        payload.setAmount(new BigDecimal(amount));
        payload.setPaymentMethod(Payment.PaymentMethod.CASH);
        return payload;
    }

    private Order orderWithBalance(String balance) {
        Order order = new Order();
        order.setId(1L);
        order.setBalanceAmount(new BigDecimal(balance));
        order.setTotal(new BigDecimal(balance));
        order.setPaidAmount(BigDecimal.ZERO);
        return order;
    }
}

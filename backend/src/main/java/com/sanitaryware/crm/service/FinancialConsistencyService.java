package com.sanitaryware.crm.service;

import com.sanitaryware.crm.entity.Order;
import com.sanitaryware.crm.entity.OrderReturn;
import com.sanitaryware.crm.entity.PurchaseOrder;
import com.sanitaryware.crm.exception.ConflictException;
import com.sanitaryware.crm.repository.OrderReturnRepository;
import com.sanitaryware.crm.repository.PaymentRepository;
import com.sanitaryware.crm.repository.DistributorPaymentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import java.math.BigDecimal;

@Service @RequiredArgsConstructor
public class FinancialConsistencyService {
    private final PaymentRepository payments;
    private final DistributorPaymentRepository supplierPayments;

    @Autowired(required = false)
    private OrderReturnRepository orderReturns;

    public void requireConsistent(Order order) {
        BigDecimal grossLedger = payments.findForOrderForUpdate(order.getId()).stream()
                .map(p -> p.getAmount()).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal refundedLedger = orderReturns != null
                ? orderReturns.findByOrderId(order.getId()).stream()
                        .map(r -> r.getRefundAmount() != null ? r.getRefundAmount() : BigDecimal.ZERO)
                        .reduce(BigDecimal.ZERO, BigDecimal::add)
                : (order.getRefundedAmount() != null ? order.getRefundedAmount() : BigDecimal.ZERO);
        BigDecimal orderRefunded = order.getRefundedAmount() != null ? order.getRefundedAmount() : BigDecimal.ZERO;
        if (orderRefunded.compareTo(refundedLedger) != 0) {
            throw new ConflictException("Recorded refunds and order return totals do not reconcile. Request financial reconciliation before changing this order.");
        }
        BigDecimal netLedger = grossLedger.subtract(refundedLedger);
        requireBalances(order.getTotal(), order.getPaidAmount(), order.getBalanceAmount(), netLedger);
    }

    public void requireConsistent(PurchaseOrder order) {
        BigDecimal ledger = supplierPayments.findForPurchaseOrderForUpdate(order.getId()).stream()
                .map(p -> p.getAmount()).reduce(BigDecimal.ZERO, BigDecimal::add);
        requireBalances(order.getTotal(), order.getPaidAmount(), order.getBalanceAmount(), ledger);
    }

    private void requireBalances(BigDecimal total, BigDecimal paid, BigDecimal balance, BigDecimal ledger) {
        if (total == null || paid == null || balance == null || paid.compareTo(ledger) != 0
                || balance.compareTo(total.subtract(ledger)) != 0 || ledger.signum() < 0 || total.compareTo(ledger) < 0) {
            throw new ConflictException("Recorded payments and order balances do not reconcile. Request financial reconciliation before changing this order.");
        }
    }

    public void requirePayableTotal(BigDecimal total, BigDecimal paid) {
        if (total.compareTo(paid) < 0) {
            throw new ConflictException("The order total cannot be reduced below recorded payments. Reverse or reconcile the payments first.");
        }
    }
}

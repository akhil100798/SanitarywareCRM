package com.sanitaryware.crm.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "orders", uniqueConstraints = {
        @UniqueConstraint(name = "uk_orders_store_number", columnNames = {"store_id", "order_number"})
})
@Data
@NoArgsConstructor
@AllArgsConstructor
public class Order {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "store_id", nullable = false)
    private Long storeId;

    @Column(name = "order_number", nullable = false, length = 50)
    private String orderNumber;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "customer_id", nullable = false)
    private Customer customer;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "quotation_id")
    private Quotation quotation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;

    @Column(nullable = false)
    private LocalDate orderDate;

    @Column
    private LocalDate deliveryDate;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private OrderStatus status = OrderStatus.PENDING;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private PaymentStatus paymentStatus = PaymentStatus.UNPAID;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal subtotal = BigDecimal.ZERO;

    @Column(nullable = false, precision = 5, scale = 2)
    private BigDecimal taxPercentage = BigDecimal.ZERO;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal taxAmount = BigDecimal.ZERO;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal discount = BigDecimal.ZERO;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal shippingCharge = BigDecimal.ZERO;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal total = BigDecimal.ZERO;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal paidAmount = BigDecimal.ZERO;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal balanceAmount = BigDecimal.ZERO;

    @Column(name = "returned_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal returnedTotal = BigDecimal.ZERO;

    @Column(name = "refunded_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal refundedAmount = BigDecimal.ZERO;

    @Column(columnDefinition = "TEXT")
    private String shippingAddress;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(length = 500)
    private String billPadImageUrl;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, fetch = FetchType.LAZY, orphanRemoval = true)
    private List<OrderItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, fetch = FetchType.LAZY)
    private List<Payment> payments = new ArrayList<>();

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private LocalDateTime updatedAt;

    public enum OrderStatus {
        PENDING,
        CONFIRMED,
        PROCESSING,
        READY_TO_SHIP,
        SHIPPED,
        DELIVERED,
        CANCELLED
    }

    public enum PaymentStatus {
        UNPAID,
        PARTIAL,
        PAID,
        REFUNDED
    }

    public void calculateTotal() {
        if (this.taxPercentage == null) this.taxPercentage = BigDecimal.ZERO;
        if (this.discount == null) this.discount = BigDecimal.ZERO;
        if (this.shippingCharge == null) this.shippingCharge = BigDecimal.ZERO;

        if (this.items == null || this.items.isEmpty()) {
            this.subtotal = BigDecimal.ZERO;
            this.taxAmount = BigDecimal.ZERO;
            this.total = shippingCharge.subtract(discount);
            if (this.total.compareTo(BigDecimal.ZERO) < 0) this.total = BigDecimal.ZERO;
            this.calculateBalance();
            return;
        }

        this.subtotal = items.stream()
                .map(item -> {
                    if (item.getLineTotal() == null) {
                        item.calculateLineTotal();
                    }
                    return item.getLineTotal();
                })
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        
        if (this.taxPercentage.compareTo(BigDecimal.ZERO) > 0) {
            this.taxAmount = subtotal.multiply(this.taxPercentage).divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP);
        } else {
            BigDecimal lineTaxSum = items.stream()
                    .filter(item -> item.getLineTotal() != null && item.getGstRate() != null && item.getGstRate().compareTo(BigDecimal.ZERO) > 0)
                    .map(item -> item.getLineTotal().multiply(item.getGstRate()).divide(BigDecimal.valueOf(100), 2, java.math.RoundingMode.HALF_UP))
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            this.taxAmount = lineTaxSum;
            if (lineTaxSum.compareTo(BigDecimal.ZERO) > 0 && this.subtotal.compareTo(BigDecimal.ZERO) > 0) {
                this.taxPercentage = lineTaxSum.multiply(BigDecimal.valueOf(100))
                        .divide(this.subtotal, 2, java.math.RoundingMode.HALF_UP);
            }
        }
        this.total = subtotal.add(taxAmount).add(shippingCharge).subtract(discount);
        if (this.total.compareTo(BigDecimal.ZERO) < 0) this.total = BigDecimal.ZERO;
        
        this.calculateBalance();
    }

    public void calculateBalance() {
        if (this.total == null) this.total = BigDecimal.ZERO;
        if (this.paidAmount == null) this.paidAmount = BigDecimal.ZERO;
        this.balanceAmount = this.total.subtract(this.paidAmount);
        this.paymentStatus = derivedPaymentStatus();
    }

    public PaymentStatus derivedPaymentStatus() {
        if (paidAmount == null || paidAmount.signum() == 0) {
            if (refundedAmount != null && refundedAmount.signum() > 0 && (total == null || total.signum() == 0)) {
                return PaymentStatus.REFUNDED;
            }
            return PaymentStatus.UNPAID;
        }
        return paidAmount.compareTo(total) >= 0 ? PaymentStatus.PAID : PaymentStatus.PARTIAL;
    }
}

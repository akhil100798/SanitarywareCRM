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
@Table(name = "order_returns", uniqueConstraints = {
        @UniqueConstraint(name = "uk_order_returns_store_number", columnNames = {"store_id", "return_number"})
})
@Data
@NoArgsConstructor
@AllArgsConstructor
public class OrderReturn {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "store_id", nullable = false)
    private Long storeId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @Column(name = "return_number", nullable = false, length = 50)
    private String returnNumber;

    @Column(name = "return_date", nullable = false)
    private LocalDate returnDate;

    @Column(length = 500)
    private String reason;

    @Column(name = "returned_subtotal", nullable = false, precision = 10, scale = 2)
    private BigDecimal returnedSubtotal = BigDecimal.ZERO;

    @Column(name = "returned_tax_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal returnedTaxAmount = BigDecimal.ZERO;

    @Column(name = "returned_discount_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal returnedDiscountAmount = BigDecimal.ZERO;

    @Column(name = "returned_total", nullable = false, precision = 10, scale = 2)
    private BigDecimal returnedTotal = BigDecimal.ZERO;

    @Column(name = "refund_amount", nullable = false, precision = 10, scale = 2)
    private BigDecimal refundAmount = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "refund_method", length = 30)
    private Payment.PaymentMethod refundMethod;

    @Column(nullable = false)
    private Boolean restocked = true;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by")
    private User createdBy;

    @OneToMany(mappedBy = "orderReturn", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<OrderReturnItem> items = new ArrayList<>();

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private LocalDateTime updatedAt;
}

package com.sanitaryware.crm.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Entity
@Table(name = "distributor_invoice_items")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DistributorInvoiceItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "distributor_invoice_id", nullable = false)
    private DistributorInvoice distributorInvoice;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id")
    private Product product;

    @Column(length = 100)
    private String sku;

    @Column(name = "hsn_code", length = 20)
    private String hsnCode;

    @Column(name = "product_name", nullable = false, length = 255)
    private String productName;

    @Column(nullable = false)
    private Integer quantity;

    @Column(name = "unit_rate", precision = 12, scale = 2)
    private BigDecimal unitRate;

    @Column(name = "store_discount_percentage", precision = 5, scale = 2)
    private BigDecimal storeDiscountPercentage;

    @Column(name = "secondary_discount_percentage", precision = 5, scale = 2)
    private BigDecimal secondaryDiscountPercentage;

    @Column(name = "net_unit_cost", precision = 12, scale = 2)
    private BigDecimal netUnitCost;

    @Column(name = "gst_rate", precision = 5, scale = 2)
    private BigDecimal gstRate;

    @Column(name = "line_total", precision = 12, scale = 2)
    private BigDecimal lineTotal;

    @Column(nullable = false)
    @Builder.Default
    private Boolean matched = false;
}

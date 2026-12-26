package com.sanitaryware.crm.service;

import com.sanitaryware.crm.dto.ReportDTO;
import com.sanitaryware.crm.entity.*;
import com.sanitaryware.crm.repository.*;
import com.sanitaryware.crm.security.TenantContext;
import com.sanitaryware.crm.util.CsvFormulaSanitizer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
@Slf4j
public class ReportServiceImpl implements ReportService {

    private final OrderRepository orderRepository;
    private final CustomerRepository customerRepository;
    private final PaymentRepository paymentRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final DistributorRepository distributorRepository;
    private final ProductRepository productRepository;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CrmMetricsService crmMetricsService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SystemSettingsRepository systemSettingsRepository;

    @Override
    public ReportDTO.SalesSummaryReport getSalesSummary(LocalDate startDate, LocalDate endDate, Long customerId, Order.OrderStatus status) {
        return CrmMetricsService.timeReport(crmMetricsService, "sales_summary",
                () -> computeSalesSummary(startDate, endDate, customerId, status));
    }

    private ReportDTO.SalesSummaryReport computeSalesSummary(LocalDate startDate, LocalDate endDate, Long customerId, Order.OrderStatus status) {
        Long storeId = TenantContext.requireStoreId();
        List<Order> sourceOrders = (startDate != null && endDate != null)
                ? orderRepository.findReportOrdersBetweenDatesByStoreId(storeId, startDate, endDate)
                : orderRepository.findByStoreId(storeId);
        List<Order> orders = sourceOrders.stream()
                .filter(o -> startDate == null || (o.getOrderDate() != null && !o.getOrderDate().isBefore(startDate)))
                .filter(o -> endDate == null || (o.getOrderDate() != null && !o.getOrderDate().isAfter(endDate)))
                .filter(o -> customerId == null || (o.getCustomer() != null && customerId.equals(o.getCustomer().getId())))
                .filter(o -> status != null ? o.getStatus() == status : o.getStatus() != Order.OrderStatus.CANCELLED)
                .sorted(Comparator.comparing(Order::getOrderDate, Comparator.nullsLast(Comparator.reverseOrder())))
                .collect(Collectors.toList());

        BigDecimal totalSales = orders.stream()
                .map(Order::getTotal)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalTax = orders.stream()
                .map(Order::getTaxAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalDiscount = orders.stream()
                .map(Order::getDiscount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal avgValue = orders.isEmpty() ? BigDecimal.ZERO : totalSales.divide(BigDecimal.valueOf(orders.size()), 2, RoundingMode.HALF_UP);

        List<ReportDTO.SalesOrderSummary> orderSummaries = orders.stream()
                .map(o -> ReportDTO.SalesOrderSummary.builder()
                        .orderId(o.getId())
                        .orderNumber(o.getOrderNumber())
                        .orderDate(o.getOrderDate())
                        .customerName(o.getCustomer() != null ? o.getCustomer().getName() : "N/A")
                        .subtotal(o.getSubtotal() != null ? o.getSubtotal() : BigDecimal.ZERO)
                        .taxAmount(o.getTaxAmount() != null ? o.getTaxAmount() : BigDecimal.ZERO)
                        .discount(o.getDiscount() != null ? o.getDiscount() : BigDecimal.ZERO)
                        .total(o.getTotal() != null ? o.getTotal() : BigDecimal.ZERO)
                        .status(o.getStatus() != null ? o.getStatus().name() : "N/A")
                        .paymentStatus(o.getPaymentStatus() != null ? o.getPaymentStatus().name() : "N/A")
                        .build())
                .collect(Collectors.toList());

        return ReportDTO.SalesSummaryReport.builder()
                .totalSales(totalSales)
                .totalOrders(orders.size())
                .totalTaxCollected(totalTax)
                .totalDiscountGiven(totalDiscount)
                .averageOrderValue(avgValue)
                .orders(orderSummaries)
                .build();
    }

    @Override
    public ReportDTO.CustomerOutstandingReport getCustomerOutstanding(Long customerId) {
        Long storeId = TenantContext.requireStoreId();
        List<Customer> customers = customerId != null
                ? customerRepository.findByIdAndStoreId(customerId, storeId).map(List::of).orElse(Collections.emptyList())
                : customerRepository.findByStoreId(storeId);

        List<ReportDTO.CustomerBalanceSummary> summaries = new ArrayList<>();
        BigDecimal totalOutstanding = BigDecimal.ZERO;

        List<Order> orders = customerId != null
                ? orderRepository.findByStoreIdAndCustomerId(storeId, customerId)
                : orderRepository.findNonCancelledOrdersForAgingByStoreId(storeId, Order.OrderStatus.CANCELLED);
        Map<Long, List<Order>> ordersByCustomerId = orders.stream()
                .filter(o -> o.getCustomer() != null)
                .collect(Collectors.groupingBy(o -> o.getCustomer().getId()));

        for (Customer c : customers) {
            List<Order> customerOrders = ordersByCustomerId.getOrDefault(c.getId(), List.of());
            BigDecimal totalBilled = customerOrders.stream()
                    .filter(o -> o.getStatus() != Order.OrderStatus.CANCELLED)
                    .map(Order::getTotal)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal totalPaid = customerOrders.stream()
                    .filter(o -> o.getStatus() != Order.OrderStatus.CANCELLED)
                    .map(Order::getPaidAmount)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal balance = customerOrders.stream()
                    .filter(o -> o.getStatus() != Order.OrderStatus.CANCELLED)
                    .map(Order::getBalanceAmount)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            if (balance.compareTo(BigDecimal.ZERO) > 0 || customerId != null) {
                summaries.add(ReportDTO.CustomerBalanceSummary.builder()
                        .customerId(c.getId())
                        .customerName(c.getName())
                        .phoneNumber(c.getPhoneNumber())
                        .company(c.getCompany())
                        .totalOrders(customerOrders.size())
                        .totalBilled(totalBilled)
                        .totalPaid(totalPaid)
                        .outstandingBalance(balance)
                        .build());
                totalOutstanding = totalOutstanding.add(balance);
            }
        }

        summaries.sort((a, b) -> b.getOutstandingBalance().compareTo(a.getOutstandingBalance()));

        return ReportDTO.CustomerOutstandingReport.builder()
                .totalOutstanding(totalOutstanding)
                .totalCustomersWithBalance(summaries.size())
                .customers(summaries)
                .build();
    }

    @Override
    public ReportDTO.DistributorOutstandingReport getDistributorOutstanding(Long distributorId) {
        Long storeId = TenantContext.requireStoreId();
        List<Distributor> distributors = distributorId != null
                ? distributorRepository.findByIdAndStoreId(distributorId, storeId).map(List::of).orElse(Collections.emptyList())
                : distributorRepository.findByStoreId(storeId);

        List<ReportDTO.DistributorBalanceSummary> summaries = new ArrayList<>();
        BigDecimal totalOutstanding = BigDecimal.ZERO;

        List<PurchaseOrder> allPos = distributorId != null
                ? purchaseOrderRepository.findByStoreIdAndDistributorId(storeId, distributorId)
                : purchaseOrderRepository.findByStoreId(storeId);
        Map<Long, List<PurchaseOrder>> posByDistributorId = allPos.stream()
                .filter(p -> p.getDistributor() != null)
                .collect(Collectors.groupingBy(p -> p.getDistributor().getId()));

        for (Distributor d : distributors) {
            List<PurchaseOrder> pos = posByDistributorId.getOrDefault(d.getId(), List.of());
            BigDecimal totalPurchased = pos.stream()
                    .filter(p -> p.getStatus() != PurchaseOrder.POStatus.CANCELLED)
                    .map(PurchaseOrder::getTotal)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal totalPaid = pos.stream()
                    .filter(p -> p.getStatus() != PurchaseOrder.POStatus.CANCELLED)
                    .map(PurchaseOrder::getPaidAmount)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal balance = d.getOutstandingBalance() != null ? d.getOutstandingBalance() : BigDecimal.ZERO;

            if (balance.compareTo(BigDecimal.ZERO) > 0 || distributorId != null) {
                summaries.add(ReportDTO.DistributorBalanceSummary.builder()
                        .distributorId(d.getId())
                        .distributorName(d.getName())
                        .contactPerson(d.getContactPerson())
                        .phoneNumber(d.getPhoneNumber())
                        .totalPurchaseOrders(pos.size())
                        .totalPurchased(totalPurchased)
                        .totalPaid(totalPaid)
                        .outstandingBalance(balance)
                        .build());
                totalOutstanding = totalOutstanding.add(balance);
            }
        }

        summaries.sort((a, b) -> b.getOutstandingBalance().compareTo(a.getOutstandingBalance()));

        return ReportDTO.DistributorOutstandingReport.builder()
                .totalOutstanding(totalOutstanding)
                .totalDistributorsWithBalance(summaries.size())
                .distributors(summaries)
                .build();
    }

    @Override
    public ReportDTO.PaymentSummaryReport getPaymentSummary(LocalDate startDate, LocalDate endDate, Payment.PaymentMethod paymentMethod) {
        Long storeId = TenantContext.requireStoreId();
        List<Payment> payments = paymentRepository.findByStoreId(storeId).stream()
                .filter(p -> startDate == null || (p.getPaymentDate() != null && !p.getPaymentDate().isBefore(startDate)))
                .filter(p -> endDate == null || (p.getPaymentDate() != null && !p.getPaymentDate().isAfter(endDate)))
                .filter(p -> paymentMethod == null || p.getPaymentMethod() == paymentMethod)
                .sorted(Comparator.comparing(Payment::getPaymentDate, Comparator.nullsLast(Comparator.reverseOrder())))
                .collect(Collectors.toList());

        BigDecimal totalReceived = payments.stream()
                .map(Payment::getAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, BigDecimal> breakdown = new HashMap<>();
        for (Payment.PaymentMethod method : Payment.PaymentMethod.values()) {
            BigDecimal sum = payments.stream()
                    .filter(p -> p.getPaymentMethod() == method)
                    .map(Payment::getAmount)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            breakdown.put(method.name(), sum);
        }

        List<ReportDTO.PaymentTransactionSummary> transactions = payments.stream()
                .map(p -> ReportDTO.PaymentTransactionSummary.builder()
                        .paymentId(p.getId())
                        .paymentNumber(p.getPaymentNumber())
                        .paymentDate(p.getPaymentDate())
                        .orderNumber(p.getOrder() != null ? p.getOrder().getOrderNumber() : "N/A")
                        .customerName(p.getOrder() != null && p.getOrder().getCustomer() != null ? p.getOrder().getCustomer().getName() : "N/A")
                        .amount(p.getAmount() != null ? p.getAmount() : BigDecimal.ZERO)
                        .paymentMethod(p.getPaymentMethod() != null ? p.getPaymentMethod().name() : "N/A")
                        .referenceNumber(p.getReferenceNumber())
                        .build())
                .collect(Collectors.toList());

        return ReportDTO.PaymentSummaryReport.builder()
                .totalReceived(totalReceived)
                .totalTransactions(payments.size())
                .paymentMethodBreakdown(breakdown)
                .recentTransactions(transactions)
                .build();
    }

    @Override
    public ReportDTO.PurchaseSummaryReport getPurchaseSummary(LocalDate startDate, LocalDate endDate, Long distributorId, PurchaseOrder.POStatus status) {
        Long storeId = TenantContext.requireStoreId();
        List<PurchaseOrder> pos = purchaseOrderRepository.findByStoreId(storeId).stream()
                .filter(p -> startDate == null || (p.getOrderDate() != null && !p.getOrderDate().isBefore(startDate)))
                .filter(p -> endDate == null || (p.getOrderDate() != null && !p.getOrderDate().isAfter(endDate)))
                .filter(p -> distributorId == null || (p.getDistributor() != null && distributorId.equals(p.getDistributor().getId())))
                .filter(p -> status != null ? p.getStatus() == status : p.getStatus() != PurchaseOrder.POStatus.CANCELLED)
                .sorted(Comparator.comparing(PurchaseOrder::getOrderDate, Comparator.nullsLast(Comparator.reverseOrder())))
                .collect(Collectors.toList());

        BigDecimal totalPurchases = pos.stream()
                .map(PurchaseOrder::getTotal)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalPaid = pos.stream()
                .map(PurchaseOrder::getPaidAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal totalPayables = pos.stream()
                .map(PurchaseOrder::getBalanceAmount)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        long receivedCount = pos.stream()
                .filter(p -> p.getStatus() == PurchaseOrder.POStatus.RECEIVED)
                .count();

        List<ReportDTO.PurchaseOrderSummary> summaries = pos.stream()
                .map(p -> ReportDTO.PurchaseOrderSummary.builder()
                        .poId(p.getId())
                        .poNumber(p.getPoNumber())
                        .orderDate(p.getOrderDate())
                        .distributorName(p.getDistributor() != null ? p.getDistributor().getName() : "N/A")
                        .subtotal(p.getSubtotal() != null ? p.getSubtotal() : BigDecimal.ZERO)
                        .taxAmount(p.getTaxAmount() != null ? p.getTaxAmount() : BigDecimal.ZERO)
                        .total(p.getTotal() != null ? p.getTotal() : BigDecimal.ZERO)
                        .paidAmount(p.getPaidAmount() != null ? p.getPaidAmount() : BigDecimal.ZERO)
                        .balanceAmount(p.getBalanceAmount() != null ? p.getBalanceAmount() : BigDecimal.ZERO)
                        .status(p.getStatus() != null ? p.getStatus().name() : "N/A")
                        .build())
                .collect(Collectors.toList());

        return ReportDTO.PurchaseSummaryReport.builder()
                .totalPurchases(totalPurchases)
                .totalOrders(pos.size())
                .totalPaid(totalPaid)
                .totalPayables(totalPayables)
                .receivedOrdersCount(receivedCount)
                .purchaseOrders(summaries)
                .build();
    }

    @Override
    public ReportDTO.InventorySummaryReport getInventorySummary(Long categoryId, Long brandId) {
        Long storeId = TenantContext.requireStoreId();
        List<Product> products = productRepository.findByStoreId(storeId).stream()
                .filter(p -> categoryId == null || (p.getCategory() != null && categoryId.equals(p.getCategory().getId())))
                .filter(p -> brandId == null || (p.getBrand() != null && brandId.equals(p.getBrand().getId())))
                .sorted(Comparator.comparing(Product::getName, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)))
                .collect(Collectors.toList());

        long totalStock = 0;
        BigDecimal totalValue = BigDecimal.ZERO;
        long lowStockCount = 0;
        long outOfStockCount = 0;
        long activeCount = 0;

        List<ReportDTO.InventoryItemSummary> items = new ArrayList<>();

        for (Product p : products) {
            int qty = p.getStockQuantity() != null ? p.getStockQuantity() : 0;
            totalStock += qty;
            if (Boolean.TRUE.equals(p.getIsActive())) activeCount++;
            if (qty <= 0) outOfStockCount++;
            else if (qty < 10) lowStockCount++;

            BigDecimal unitPrice = (p.getPurchasePrice() != null && p.getPurchasePrice().compareTo(BigDecimal.ZERO) >= 0)
                    ? p.getPurchasePrice()
                    : BigDecimal.ZERO;
            BigDecimal itemTotal = unitPrice.multiply(BigDecimal.valueOf(qty));
            totalValue = totalValue.add(itemTotal);

            items.add(ReportDTO.InventoryItemSummary.builder()
                    .productId(p.getId())
                    .productName(p.getName())
                    .sku(p.getSku())
                    .barcode(p.getBarcode())
                    .hsnCode(p.getHsnCode())
                    .brandName(p.getBrand() != null ? p.getBrand().getName() : "N/A")
                    .categoryName(p.getCategory() != null ? p.getCategory().getName() : "N/A")
                    .stockQuantity(qty)
                    .purchasePrice(p.getPurchasePrice())
                    .sellingPrice(p.getSellingPrice())
                    .totalValue(itemTotal)
                    .isLowStock(qty < 10)
                    .build());
        }

        return ReportDTO.InventorySummaryReport.builder()
                .totalProducts(products.size())
                .activeProducts(activeCount)
                .totalStockQuantity(totalStock)
                .totalInventoryValue(totalValue)
                .lowStockCount(lowStockCount)
                .outOfStockCount(outOfStockCount)
                .items(items)
                .build();
    }

    @Override
    public ReportDTO.GstTaxSummaryReport getGstTaxSummary(LocalDate startDate, LocalDate endDate) {
        return CrmMetricsService.timeReport(crmMetricsService, "gst_summary",
                () -> computeGstTaxSummary(startDate, endDate));
    }

    private ReportDTO.GstTaxSummaryReport computeGstTaxSummary(LocalDate startDate, LocalDate endDate) {
        Long storeId = TenantContext.requireStoreId();
        List<Order> sourceOrders = (startDate != null && endDate != null)
                ? orderRepository.findReportOrdersBetweenDatesByStoreId(storeId, startDate, endDate)
                : orderRepository.findReportOrdersByStoreId(storeId);
        List<Order> orders = sourceOrders.stream()
                .filter(o -> o.getStatus() != Order.OrderStatus.CANCELLED)
                .filter(o -> startDate == null || (o.getOrderDate() != null && !o.getOrderDate().isBefore(startDate)))
                .filter(o -> endDate == null || (o.getOrderDate() != null && !o.getOrderDate().isAfter(endDate)))
                .sorted(Comparator.comparing(Order::getOrderDate, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();

        BigDecimal totalTaxable = BigDecimal.ZERO;
        BigDecimal totalCgst = BigDecimal.ZERO;
        BigDecimal totalSgst = BigDecimal.ZERO;
        BigDecimal totalIgst = BigDecimal.ZERO;
        BigDecimal totalTax = BigDecimal.ZERO;
        BigDecimal totalInvoiceAmt = BigDecimal.ZERO;

        SystemSettings storeSettings = systemSettingsRepository != null
                ? systemSettingsRepository.findByStoreId(storeId).orElse(null)
                : null;
        String storeStateCode = extractStateCode(storeSettings != null ? storeSettings.getGstNumber() : null);
        String storeState = storeSettings != null ? normalizeState(storeSettings.getState()) : "";
        boolean storeStateMissing = false;

        Map<String, ReportDTO.GstHsnBreakdown> hsnMap = new HashMap<>();
        List<ReportDTO.GstInvoiceItem> invoiceItems = new ArrayList<>();

        for (Order o : orders) {
            if (storeStateCode.isEmpty() && storeState.isEmpty() && o.getCustomer() != null) {
                String custGstCode = extractStateCode(o.getCustomer().getGstNumber());
                String custState = normalizeState(o.getCustomer().getState());
                if (!custGstCode.isEmpty() || !custState.isEmpty()) {
                    storeStateMissing = true;
                }
            }
            BigDecimal invTaxable = o.getSubtotal() != null ? o.getSubtotal() : BigDecimal.ZERO;
            BigDecimal invTax = o.getTaxAmount() != null ? o.getTaxAmount() : BigDecimal.ZERO;
            BigDecimal invTotal = o.getTotal() != null ? o.getTotal() : BigDecimal.ZERO;

            boolean isInterState = isInterStateOrder(storeStateCode, storeState, o.getCustomer());
            BigDecimal invCgst;
            BigDecimal invSgst;
            BigDecimal invIgst;
            if (isInterState) {
                invCgst = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
                invSgst = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
                invIgst = invTax;
            } else {
                invCgst = invTax.divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
                invSgst = invTax.subtract(invCgst);
                invIgst = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            }

            totalTaxable = totalTaxable.add(invTaxable);
            totalCgst = totalCgst.add(invCgst);
            totalSgst = totalSgst.add(invSgst);
            totalIgst = totalIgst.add(invIgst);
            totalTax = totalTax.add(invTax);
            totalInvoiceAmt = totalInvoiceAmt.add(invTotal);

            String gstin = (o.getCustomer() != null && o.getCustomer().getGstNumber() != null)
                    ? o.getCustomer().getGstNumber() : "URP";

            invoiceItems.add(ReportDTO.GstInvoiceItem.builder()
                    .invoiceNumber(o.getOrderNumber())
                    .invoiceDate(o.getOrderDate())
                    .customerName(o.getCustomer() != null ? o.getCustomer().getName() : "Direct Customer")
                    .gstin(gstin)
                    .taxableAmount(invTaxable)
                    .cgstAmount(invCgst)
                    .sgstAmount(invSgst)
                    .igstAmount(invIgst)
                    .totalTax(invTax)
                    .invoiceTotal(invTotal)
                    .build());

            if (o.getItems() != null) {
                for (OrderItem item : o.getItems()) {
                    String hsn = (item.getHsnCode() != null && !item.getHsnCode().isBlank())
                            ? item.getHsnCode()
                            : (item.getProduct() != null && item.getProduct().getHsnCode() != null
                            ? item.getProduct().getHsnCode() : "6910");

                    BigDecimal itemTaxable = item.getLineTotal() != null ? item.getLineTotal() : BigDecimal.ZERO;
                    BigDecimal rate = item.getGstRate() != null ? item.getGstRate() : BigDecimal.valueOf(18.0);
                    BigDecimal itemTax = itemTaxable.multiply(rate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
                    BigDecimal itemCgst;
                    BigDecimal itemSgst;
                    BigDecimal itemIgst;
                    if (isInterState) {
                        itemCgst = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
                        itemSgst = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
                        itemIgst = itemTax;
                    } else {
                        itemCgst = itemTax.divide(BigDecimal.valueOf(2), 2, RoundingMode.HALF_UP);
                        itemSgst = itemTax.subtract(itemCgst);
                        itemIgst = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
                    }

                    hsnMap.compute(hsn, (k, existing) -> {
                        if (existing == null) {
                            return ReportDTO.GstHsnBreakdown.builder()
                                    .hsnCode(k)
                                    .description("Sanitaryware Ceramic Products")
                                    .taxRate(rate)
                                    .taxableAmount(itemTaxable)
                                    .cgstAmount(itemCgst)
                                    .sgstAmount(itemSgst)
                                    .igstAmount(itemIgst)
                                    .totalTax(itemTax)
                                    .build();
                        } else {
                            existing.setTaxableAmount(existing.getTaxableAmount().add(itemTaxable));
                            existing.setCgstAmount(existing.getCgstAmount().add(itemCgst));
                            existing.setSgstAmount(existing.getSgstAmount().add(itemSgst));
                            existing.setIgstAmount(existing.getIgstAmount().add(itemIgst));
                            existing.setTotalTax(existing.getTotalTax().add(itemTax));
                            return existing;
                        }
                    });
                }
            }
        }

        return ReportDTO.GstTaxSummaryReport.builder()
                .totalTaxableAmount(totalTaxable)
                .totalCgst(totalCgst)
                .totalSgst(totalSgst)
                .totalIgst(totalIgst)
                .totalTax(totalTax)
                .totalInvoiceAmount(totalInvoiceAmt)
                .totalInvoices(orders.size())
                .storeStateMissing(storeStateMissing)
                .hsnBreakdowns(new ArrayList<>(hsnMap.values()))
                .invoices(invoiceItems)
                .build();
    }

    private String extractStateCode(String gstin) {
        if (gstin == null) return "";
        String trimmed = gstin.trim();
        return trimmed.length() >= 2 ? trimmed.substring(0, 2) : "";
    }

    private String normalizeState(String state) {
        return state == null ? "" : state.trim().toLowerCase(Locale.ROOT);
    }

    private boolean isInterStateOrder(String storeStateCode, String storeState, Customer customer) {
        if (customer == null) return false;
        String custStateCode = extractStateCode(customer.getGstNumber());
        String custState = normalizeState(customer.getState());
        if (!storeStateCode.isEmpty() && !custStateCode.isEmpty()) {
            return !storeStateCode.equalsIgnoreCase(custStateCode);
        }
        if (!storeState.isEmpty() && !custState.isEmpty()) {
            return !storeState.equalsIgnoreCase(custState);
        }
        return false;
    }

    @Override
    public byte[] exportGstTaxSummary(LocalDate startDate, LocalDate endDate, String format) {
        ReportDTO.GstTaxSummaryReport report = getGstTaxSummary(startDate, endDate);
        boolean isExcel = "xlsx".equalsIgnoreCase(format) || "excel".equalsIgnoreCase(format);

        if (isExcel) {
            try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                Sheet sheet = workbook.createSheet("GST_Tax_Summary");
                Row header = sheet.createRow(0);
                String[] columns = {"Invoice No", "Date", "Customer Name", "GSTIN", "Taxable (INR)", "CGST (INR)", "SGST (INR)", "IGST (INR)", "Total Tax (INR)", "Invoice Total (INR)"};
                for (int i = 0; i < columns.length; i++) {
                    Cell cell = header.createCell(i);
                    cell.setCellValue(columns[i]);
                }

                int rowIdx = 1;
                for (ReportDTO.GstInvoiceItem item : report.getInvoices()) {
                    Row row = sheet.createRow(rowIdx++);
                    row.createCell(0).setCellValue(CsvFormulaSanitizer.sanitize(item.getInvoiceNumber()));
                    row.createCell(1).setCellValue(CsvFormulaSanitizer.sanitize(item.getInvoiceDate()));
                    row.createCell(2).setCellValue(CsvFormulaSanitizer.sanitize(item.getCustomerName()));
                    row.createCell(3).setCellValue(CsvFormulaSanitizer.sanitize(item.getGstin()));
                    row.createCell(4).setCellValue(item.getTaxableAmount() != null ? item.getTaxableAmount().doubleValue() : 0.0);
                    row.createCell(5).setCellValue(item.getCgstAmount() != null ? item.getCgstAmount().doubleValue() : 0.0);
                    row.createCell(6).setCellValue(item.getSgstAmount() != null ? item.getSgstAmount().doubleValue() : 0.0);
                    row.createCell(7).setCellValue(item.getIgstAmount() != null ? item.getIgstAmount().doubleValue() : 0.0);
                    row.createCell(8).setCellValue(item.getTotalTax() != null ? item.getTotalTax().doubleValue() : 0.0);
                    row.createCell(9).setCellValue(item.getInvoiceTotal() != null ? item.getInvoiceTotal().doubleValue() : 0.0);
                }

                for (int i = 0; i < columns.length; i++) {
                    sheet.autoSizeColumn(i);
                }
                workbook.write(out);
                return out.toByteArray();
            } catch (IOException e) {
                log.error("Failed to generate Excel GST report", e);
                throw new RuntimeException("Excel export failed", e);
            }
        } else {
            StringBuilder sb = new StringBuilder();
            sb.append("Invoice No,Date,Customer Name,GSTIN,Taxable (INR),CGST (INR),SGST (INR),IGST (INR),Total Tax (INR),Invoice Total (INR)\r\n");
            for (ReportDTO.GstInvoiceItem item : report.getInvoices()) {
                sb.append(escapeCsv(CsvFormulaSanitizer.sanitize(item.getInvoiceNumber()))).append(",")
                        .append(escapeCsv(CsvFormulaSanitizer.sanitize(item.getInvoiceDate()))).append(",")
                        .append(escapeCsv(CsvFormulaSanitizer.sanitize(item.getCustomerName()))).append(",")
                        .append(escapeCsv(CsvFormulaSanitizer.sanitize(item.getGstin()))).append(",")
                        .append(item.getTaxableAmount()).append(",")
                        .append(item.getCgstAmount()).append(",")
                        .append(item.getSgstAmount()).append(",")
                        .append(item.getIgstAmount()).append(",")
                        .append(item.getTotalTax()).append(",")
                        .append(item.getInvoiceTotal()).append("\r\n");
            }
            return sb.toString().getBytes(StandardCharsets.UTF_8);
        }
    }

    @Override
    public ReportDTO.PaymentAgingReport getPaymentAgingReport(String customerType) {
        return CrmMetricsService.timeReport(crmMetricsService, "payment_aging",
                () -> computePaymentAgingReport(customerType));
    }

    private ReportDTO.PaymentAgingReport computePaymentAgingReport(String customerType) {
        Long storeId = TenantContext.requireStoreId();
        LocalDate today = LocalDate.now();
        List<Customer> customers = customerRepository.findByStoreId(storeId).stream()
                .filter(c -> customerType == null || customerType.isBlank() || customerType.equalsIgnoreCase("ALL")
                        || (c.getCustomerType() != null && c.getCustomerType().name().equalsIgnoreCase(customerType)))
                .toList();

        List<Order> allOrders = orderRepository.findNonCancelledOrdersForAgingByStoreId(storeId, Order.OrderStatus.CANCELLED);
        Map<Long, List<Order>> ordersByCustomerId = allOrders.stream()
                .filter(o -> o.getCustomer() != null)
                .collect(Collectors.groupingBy(o -> o.getCustomer().getId()));

        BigDecimal grandTotalOutstanding = BigDecimal.ZERO;
        BigDecimal grandB0To30 = BigDecimal.ZERO;
        BigDecimal grandB31To60 = BigDecimal.ZERO;
        BigDecimal grandB61To90 = BigDecimal.ZERO;
        BigDecimal grandB90Plus = BigDecimal.ZERO;

        List<ReportDTO.CustomerAgingItem> agingItems = new ArrayList<>();

        for (Customer c : customers) {
            List<Order> customerOrders = ordersByCustomerId.getOrDefault(c.getId(), List.of()).stream()
                    .sorted(Comparator.comparing(Order::getOrderDate, Comparator.nullsLast(Comparator.naturalOrder())))
                    .toList();

            BigDecimal billed = customerOrders.stream()
                    .map(Order::getTotal)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal paid = customerOrders.stream()
                    .map(Order::getPaidAmount)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal balance = billed.subtract(paid);
            if (balance.compareTo(BigDecimal.ZERO) > 0) {

                BigDecimal b0To30 = BigDecimal.ZERO;
                BigDecimal b31To60 = BigDecimal.ZERO;
                BigDecimal b61To90 = BigDecimal.ZERO;
                BigDecimal b90Plus = BigDecimal.ZERO;

                BigDecimal remainingUnpaid = balance;
                LocalDate oldestUnpaid = null;

                // Allocate balance to buckets according to order age
                for (Order o : customerOrders) {
                    if (remainingUnpaid.compareTo(BigDecimal.ZERO) <= 0) break;
                    LocalDate oDate = o.getOrderDate() != null ? o.getOrderDate() : today;
                    if (oldestUnpaid == null) {
                        oldestUnpaid = oDate;
                    }
                    long days = ChronoUnit.DAYS.between(oDate, today);
                    BigDecimal chunk = o.getTotal() != null ? o.getTotal().min(remainingUnpaid) : remainingUnpaid;

                    if (days <= 30) {
                        b0To30 = b0To30.add(chunk);
                    } else if (days <= 60) {
                        b31To60 = b31To60.add(chunk);
                    } else if (days <= 90) {
                        b61To90 = b61To90.add(chunk);
                    } else {
                        b90Plus = b90Plus.add(chunk);
                    }
                    remainingUnpaid = remainingUnpaid.subtract(chunk);
                }

                if (remainingUnpaid.compareTo(BigDecimal.ZERO) > 0) {
                    b90Plus = b90Plus.add(remainingUnpaid);
                }

                grandTotalOutstanding = grandTotalOutstanding.add(balance);
                grandB0To30 = grandB0To30.add(b0To30);
                grandB31To60 = grandB31To60.add(b31To60);
                grandB61To90 = grandB61To90.add(b61To90);
                grandB90Plus = grandB90Plus.add(b90Plus);

                agingItems.add(ReportDTO.CustomerAgingItem.builder()
                        .customerId(c.getId())
                        .customerName(c.getName())
                        .phoneNumber(c.getPhoneNumber())
                        .customerType(c.getCustomerType() != null ? c.getCustomerType().name() : "RETAIL")
                        .totalOutstanding(balance)
                        .bucket0To30(b0To30)
                        .bucket31To60(b31To60)
                        .bucket61To90(b61To90)
                        .bucket90Plus(b90Plus)
                        .oldestUnpaidInvoiceDate(oldestUnpaid)
                        .build());
            }
        }

        agingItems.sort(Comparator.comparing(ReportDTO.CustomerAgingItem::getTotalOutstanding).reversed());

        return ReportDTO.PaymentAgingReport.builder()
                .totalOutstanding(grandTotalOutstanding)
                .totalCustomers(agingItems.size())
                .bucket0To30(grandB0To30)
                .bucket31To60(grandB31To60)
                .bucket61To90(grandB61To90)
                .bucket90Plus(grandB90Plus)
                .items(agingItems)
                .build();
    }

    @Override
    public byte[] exportPaymentAgingReport(String customerType, String format) {
        ReportDTO.PaymentAgingReport report = getPaymentAgingReport(customerType);
        boolean isExcel = "xlsx".equalsIgnoreCase(format) || "excel".equalsIgnoreCase(format);

        if (isExcel) {
            try (Workbook workbook = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                Sheet sheet = workbook.createSheet("Payment_Aging_Report");
                Row header = sheet.createRow(0);
                String[] columns = {"Customer Name", "Phone", "Type", "Total Balance (INR)", "0-30 Days", "31-60 Days", "61-90 Days", "90+ Days", "Oldest Due Date"};
                for (int i = 0; i < columns.length; i++) {
                    Cell cell = header.createCell(i);
                    cell.setCellValue(columns[i]);
                }

                int rowIdx = 1;
                for (ReportDTO.CustomerAgingItem item : report.getItems()) {
                    Row row = sheet.createRow(rowIdx++);
                    row.createCell(0).setCellValue(CsvFormulaSanitizer.sanitize(item.getCustomerName()));
                    row.createCell(1).setCellValue(CsvFormulaSanitizer.sanitize(item.getPhoneNumber()));
                    row.createCell(2).setCellValue(CsvFormulaSanitizer.sanitize(item.getCustomerType()));
                    row.createCell(3).setCellValue(item.getTotalOutstanding() != null ? item.getTotalOutstanding().doubleValue() : 0.0);
                    row.createCell(4).setCellValue(item.getBucket0To30() != null ? item.getBucket0To30().doubleValue() : 0.0);
                    row.createCell(5).setCellValue(item.getBucket31To60() != null ? item.getBucket31To60().doubleValue() : 0.0);
                    row.createCell(6).setCellValue(item.getBucket61To90() != null ? item.getBucket61To90().doubleValue() : 0.0);
                    row.createCell(7).setCellValue(item.getBucket90Plus() != null ? item.getBucket90Plus().doubleValue() : 0.0);
                    row.createCell(8).setCellValue(CsvFormulaSanitizer.sanitize(item.getOldestUnpaidInvoiceDate()));
                }

                for (int i = 0; i < columns.length; i++) {
                    sheet.autoSizeColumn(i);
                }
                workbook.write(out);
                return out.toByteArray();
            } catch (IOException e) {
                log.error("Failed to generate Excel Aging report", e);
                throw new RuntimeException("Excel export failed", e);
            }
        } else {
            StringBuilder sb = new StringBuilder();
            sb.append("Customer Name,Phone,Type,Total Balance (INR),0-30 Days,31-60 Days,61-90 Days,90+ Days,Oldest Due Date\r\n");
            for (ReportDTO.CustomerAgingItem item : report.getItems()) {
                sb.append(escapeCsv(CsvFormulaSanitizer.sanitize(item.getCustomerName()))).append(",")
                        .append(escapeCsv(CsvFormulaSanitizer.sanitize(item.getPhoneNumber()))).append(",")
                        .append(escapeCsv(CsvFormulaSanitizer.sanitize(item.getCustomerType()))).append(",")
                        .append(item.getTotalOutstanding()).append(",")
                        .append(item.getBucket0To30()).append(",")
                        .append(item.getBucket31To60()).append(",")
                        .append(item.getBucket61To90()).append(",")
                        .append(item.getBucket90Plus()).append(",")
                        .append(escapeCsv(CsvFormulaSanitizer.sanitize(item.getOldestUnpaidInvoiceDate()))).append("\r\n");
            }
            return sb.toString().getBytes(StandardCharsets.UTF_8);
        }
    }

    @Override
    public ReportDTO.DeadStockReport getDeadStockReport(Integer dormantDaysThreshold) {
        Long storeId = TenantContext.requireStoreId();
        int threshold = (dormantDaysThreshold != null && dormantDaysThreshold > 0) ? dormantDaysThreshold : 60;
        LocalDate cutoff = LocalDate.now().minusDays(threshold);
        LocalDate today = LocalDate.now();

        List<Product> products = productRepository.findByStoreId(storeId);
        Map<Long, LocalDate> lastSaleDates = new HashMap<>();
        orderRepository.findLastSoldDatesByStoreId(storeId, Order.OrderStatus.CANCELLED).forEach(row -> {
            if (row.getProductId() != null && row.getLastSoldDate() != null) {
                lastSaleDates.put(row.getProductId(), row.getLastSoldDate());
            }
        });

        List<ReportDTO.DeadStockItem> items = new ArrayList<>();
        long totalStock = 0;
        BigDecimal totalVal = BigDecimal.ZERO;

        for (Product p : products) {
            int qty = p.getStockQuantity() != null ? p.getStockQuantity() : 0;
            if (qty <= 0) continue; // Only report items with physical stock sitting in warehouse

            LocalDate lastSale = lastSaleDates.get(p.getId());
            boolean isDormant = (lastSale == null) || lastSale.isBefore(cutoff);

            if (isDormant) {
                long days = lastSale != null ? ChronoUnit.DAYS.between(lastSale, today) : 999;
                BigDecimal unitPrice = p.getPurchasePrice() != null ? p.getPurchasePrice() : p.getSellingPrice();
                if (unitPrice == null) unitPrice = BigDecimal.ZERO;
                BigDecimal stockValue = unitPrice.multiply(BigDecimal.valueOf(qty));

                totalStock += qty;
                totalVal = totalVal.add(stockValue);

                items.add(ReportDTO.DeadStockItem.builder()
                        .productId(p.getId())
                        .productName(p.getName())
                        .sku(p.getSku())
                        .brandName(p.getBrand() != null ? p.getBrand().getName() : "Generic")
                        .categoryName(p.getCategory() != null ? p.getCategory().getName() : "General")
                        .currentStock(qty)
                        .unitPrice(unitPrice)
                        .stockValue(stockValue)
                        .lastSaleDate(lastSale)
                        .daysDormant(days)
                        .build());
            }
        }

        items.sort(Comparator.comparing(ReportDTO.DeadStockItem::getStockValue).reversed());

        return ReportDTO.DeadStockReport.builder()
                .totalDormantProducts(items.size())
                .totalDormantStock(totalStock)
                .totalDormantValue(totalVal)
                .items(items)
                .build();
    }

    @Override
    public ReportDTO.BrandMarginReport getBrandMarginReport(LocalDate startDate, LocalDate endDate) {
        Long storeId = TenantContext.requireStoreId();
        List<Order> sourceOrders = (startDate != null && endDate != null)
                ? orderRepository.findReportOrdersBetweenDatesByStoreId(storeId, startDate, endDate)
                : orderRepository.findReportOrdersByStoreId(storeId);
        List<Order> orders = sourceOrders.stream()
                .filter(o -> o.getStatus() != Order.OrderStatus.CANCELLED)
                .filter(o -> startDate == null || (o.getOrderDate() != null && !o.getOrderDate().isBefore(startDate)))
                .filter(o -> endDate == null || (o.getOrderDate() != null && !o.getOrderDate().isAfter(endDate)))
                .toList();

        Map<String, BrandAggregator> brandMap = new HashMap<>();

        for (Order o : orders) {
            if (o.getItems() != null) {
                for (OrderItem oi : o.getItems()) {
                    String brandName = (oi.getProduct() != null && oi.getProduct().getBrand() != null)
                            ? oi.getProduct().getBrand().getName()
                            : "Unbranded / General";
                    Long brandId = (oi.getProduct() != null && oi.getProduct().getBrand() != null)
                            ? oi.getProduct().getBrand().getId() : 0L;

                    int qty = oi.getQuantity() != null ? oi.getQuantity() : 1;
                    BigDecimal rev = oi.getLineTotal() != null ? oi.getLineTotal() : BigDecimal.ZERO;

                    BigDecimal unitPurchasePrice = (oi.getProduct() != null) ? oi.getProduct().getPurchasePrice() : null;
                    boolean hasCost = unitPurchasePrice != null && unitPurchasePrice.compareTo(BigDecimal.ZERO) > 0;
                    BigDecimal totalCost = hasCost ? unitPurchasePrice.multiply(BigDecimal.valueOf(qty)) : BigDecimal.ZERO;
                    BigDecimal knownCostRev = hasCost ? rev : BigDecimal.ZERO;

                    brandMap.compute(brandName, (k, agg) -> {
                        if (agg == null) {
                            return new BrandAggregator(brandId, k, qty, rev, knownCostRev, totalCost);
                        } else {
                            agg.unitsSold += qty;
                            agg.revenue = agg.revenue.add(rev);
                            agg.knownCostRevenue = agg.knownCostRevenue.add(knownCostRev);
                            agg.cost = agg.cost.add(totalCost);
                            return agg;
                        }
                    });
                }
            }
        }

        BigDecimal grandRev = BigDecimal.ZERO;
        BigDecimal grandKnownCostRev = BigDecimal.ZERO;
        BigDecimal grandCost = BigDecimal.ZERO;
        List<ReportDTO.BrandMarginItem> items = new ArrayList<>();

        for (BrandAggregator agg : brandMap.values()) {
            BigDecimal margin = agg.knownCostRevenue.subtract(agg.cost);
            BigDecimal marginPct = agg.knownCostRevenue.compareTo(BigDecimal.ZERO) > 0
                    ? margin.multiply(BigDecimal.valueOf(100)).divide(agg.knownCostRevenue, 2, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;

            grandRev = grandRev.add(agg.revenue);
            grandKnownCostRev = grandKnownCostRev.add(agg.knownCostRevenue);
            grandCost = grandCost.add(agg.cost);

            items.add(ReportDTO.BrandMarginItem.builder()
                    .brandId(agg.brandId)
                    .brandName(agg.brandName)
                    .unitsSold(agg.unitsSold)
                    .revenue(agg.revenue)
                    .costOfGoodsSold(agg.cost)
                    .grossMargin(margin)
                    .marginPercentage(marginPct)
                    .build());
        }

        items.sort(Comparator.comparing(ReportDTO.BrandMarginItem::getGrossMargin).reversed());

        BigDecimal grandMargin = grandKnownCostRev.subtract(grandCost);
        BigDecimal grandPct = grandKnownCostRev.compareTo(BigDecimal.ZERO) > 0
                ? grandMargin.multiply(BigDecimal.valueOf(100)).divide(grandKnownCostRev, 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        return ReportDTO.BrandMarginReport.builder()
                .totalRevenue(grandRev)
                .totalCost(grandCost)
                .totalGrossMargin(grandMargin)
                .overallMarginPercentage(grandPct)
                .items(items)
                .build();
    }

    private static class BrandAggregator {
        Long brandId;
        String brandName;
        long unitsSold;
        BigDecimal revenue;
        BigDecimal knownCostRevenue;
        BigDecimal cost;

        BrandAggregator(Long brandId, String brandName, long unitsSold, BigDecimal revenue, BigDecimal knownCostRevenue, BigDecimal cost) {
            this.brandId = brandId;
            this.brandName = brandName;
            this.unitsSold = unitsSold;
            this.revenue = revenue;
            this.knownCostRevenue = knownCostRevenue;
            this.cost = cost;
        }
    }

    private String escapeCsv(String val) {
        if (val == null) return "";
        if (val.contains(",") || val.contains("\"") || val.contains("\n") || val.contains("\r")) {
            return "\"" + val.replace("\"", "\"\"") + "\"";
        }
        return val;
    }
}

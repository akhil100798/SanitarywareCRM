package com.sanitaryware.crm.service;

import com.sanitaryware.crm.config.StoreCacheEvictor;
import com.sanitaryware.crm.dto.OrderDTO;
import com.sanitaryware.crm.entity.*;
import com.sanitaryware.crm.exception.ResourceNotFoundException;
import com.sanitaryware.crm.mapper.OrderMapper;
import com.sanitaryware.crm.repository.*;
import com.sanitaryware.crm.security.TenantContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
public class OrderServiceImpl implements OrderService {

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private QuotationRepository quotationRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private OrderMapper orderMapper;

    @Autowired
    private AccessControlService accessControlService;

    @Autowired
    private PdfGeneratorService pdfGeneratorService;

    @Autowired
    private AuditService auditService;

    @Autowired
    private DiscountResolutionService discountResolutionService;

    @Autowired
    private InventoryService inventoryService;

    @Autowired
    private FinancialConsistencyService financialConsistency;

    @Autowired(required = false)
    private PaymentIdempotencyService idempotency;

    @Autowired(required = false)
    private StoreCacheEvictor storeCacheEvictor;

    private void evictDashboard(Long storeId) {
        if (storeCacheEvictor != null) {
            storeCacheEvictor.evictDashboardStatsForStore(storeId);
        }
    }

    @jakarta.persistence.PersistenceContext
    private jakarta.persistence.EntityManager entityManager;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    @Override
    public OrderDTO createOrder(OrderDTO orderDTO) {
        return createOrder(orderDTO, null);
    }

    @Override
    public OrderDTO createOrder(OrderDTO orderDTO, String key) {
        Long storeId = TenantContext.requireStoreId();
        validateOrderDTO(orderDTO);
        User currentUser = null;
        String fingerprint = null;
        if (key != null) {
            if (idempotency == null) {
                throw new IllegalStateException("Idempotency service is unavailable");
            }
            currentUser = accessControlService.currentUser();
            fingerprint = buildOrderIdempotencyFingerprint(orderDTO);
            var replay = idempotency.replay(currentUser.getId(), "CREATE_ORDER", key, fingerprint,
                    OrderDTO.class, orderId -> orderRepository.existsByIdAndStoreId(orderId, storeId), "order");
            if (replay.isPresent()) {
                return replay.get();
            }
        }

        Order order = orderMapper.toEntity(orderDTO);
        order.setStoreId(storeId);
        
        if (order.getOrderNumber() == null || order.getOrderNumber().isEmpty()) {
            order.setOrderNumber(generateOrderNumber());
        }
        if (order.getOrderDate() == null) {
            order.setOrderDate(LocalDate.now());
        }
        if (orderDTO.getStatus() != null && !orderDTO.getStatus().isBlank()) {
            order.setStatus(parseOrderStatus(orderDTO.getStatus()));
        }
        OrderStateValidator.validateCreation(order.getStatus());

        if (currentUser == null) {
            currentUser = accessControlService.currentUser();
        }
        LocalDate orderDate = orderDTO.getOrderDate() == null ? LocalDate.now() : orderDTO.getOrderDate();
        List<DiscountResolutionService.DiscountCapOverride> discountOverrides = discountResolutionService.validateDiscounts(
                storeId, orderDTO.getCustomerId(), orderDate, discountLines(orderDTO.getItems()), currentUser);
        order.setCreatedBy(currentUser);

        if (orderDTO.getItems() != null) {
            List<OrderItem> items = orderDTO.getItems().stream()
                    .map(itemDTO -> orderMapper.toItemEntity(itemDTO, order))
                    .collect(Collectors.toList());
            order.setItems(items);
            
            // Reserve stock when an order enters fulfillment
            if (reservesStock(order.getStatus())) {
                inventoryService.changeReservation(Map.of(), inventoryService.quantities(items));
            }
        }

        order.calculateTotal();
        Order savedOrder = orderRepository.save(order);

        auditService.logEvent("CREATE", "ORDER", savedOrder.getId(),
                "Created order " + savedOrder.getOrderNumber() + " with total Rs. " + savedOrder.getTotal() + " (status: " + savedOrder.getStatus() + ")");
        discountResolutionService.auditOverrides(auditService, "ORDER", savedOrder.getId(), discountOverrides);

        OrderDTO response = orderMapper.toDTO(savedOrder);
        if (key != null) {
            orderRepository.flush();
            idempotency.remember(currentUser.getId(), "CREATE_ORDER", key, fingerprint, savedOrder.getId(), response);
        }
        evictDashboard(storeId);
        return response;
    }

    private String buildOrderIdempotencyFingerprint(OrderDTO orderDTO) {
        List<List<Object>> itemParts = orderDTO.getItems() == null ? List.of() : orderDTO.getItems().stream()
                .map(item -> List.<Object>of(
                        item.getProductId() != null ? item.getProductId() : "",
                        item.getQuantity() != null ? item.getQuantity() : "",
                        normalizeDecimal(item.getUnitPrice()),
                        normalizeDecimal(item.getDiscountPercentage()),
                        normalizeDecimal(item.getGstRate())
                ))
                .collect(Collectors.toList());
        return idempotency.fingerprint(
                orderDTO.getCustomerId(),
                orderDTO.getOrderDate(),
                orderDTO.getDeliveryDate(),
                orderDTO.getStatus(),
                normalizeDecimal(orderDTO.getTaxPercentage()),
                normalizeDecimal(orderDTO.getDiscount()),
                normalizeDecimal(orderDTO.getShippingCharge()),
                orderDTO.getShippingAddress(),
                orderDTO.getNotes(),
                itemParts
        );
    }

    private String normalizeDecimal(BigDecimal value) {
        return value == null ? "" : value.stripTrailingZeros().toPlainString();
    }

    @Override
    public OrderDTO createOrderFromQuotation(Long quotationId) {
        Long storeId = TenantContext.requireStoreId();
        Quotation quotation = quotationRepository.findByIdAndStoreIdForUpdate(quotationId, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Quotation not found with id: " + quotationId));
        entityManager.refresh(quotation, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);

        accessControlService.requireQuotationAccess(quotation);
        if (quotation.getItems().stream().anyMatch(item -> item.getProduct() == null
                || !Boolean.TRUE.equals(item.getProduct().getIsAvailable()))) {
            throw new IllegalArgumentException(
                    "This quotation contains a product that is currently unavailable; update the quotation before converting it.");
        }

        if (quotation.getStatus() == Quotation.QuotationStatus.CONVERTED) {
            throw new IllegalArgumentException("Quotation has already been converted to an order");
        }
        if (quotation.getStatus() == Quotation.QuotationStatus.REJECTED) {
            throw new IllegalArgumentException("Cannot convert a rejected quotation");
        }
        if (quotation.getStatus() == Quotation.QuotationStatus.EXPIRED || (quotation.getValidUntil() != null && quotation.getValidUntil().isBefore(LocalDate.now()))) {
            throw new IllegalArgumentException("Cannot convert an expired quotation to an order");
        }

        User currentUser = accessControlService.currentUser();
        List<DiscountResolutionService.DiscountCapOverride> discountOverrides = discountResolutionService.validateDiscounts(
                storeId, quotation.getCustomer().getId(), LocalDate.now(),
                quotation.getItems().stream()
                        .map(item -> new DiscountResolutionService.DiscountLine(
                                item.getProduct().getId(), item.getDiscountPercentage()))
                        .collect(Collectors.toList()), currentUser);

        Order order = new Order();
        order.setStoreId(storeId);
        order.setOrderNumber(generateOrderNumber());
        order.setCustomer(quotation.getCustomer());
        order.setQuotation(quotation);
        order.setOrderDate(LocalDate.now());
        order.setStatus(Order.OrderStatus.PENDING);
        order.setPaymentStatus(Order.PaymentStatus.UNPAID);
        order.setTaxPercentage(quotation.getTaxPercentage());
        order.setDiscount(quotation.getDiscount());
        order.setNotes("Created from Quotation: " + quotation.getQuotationNumber());

        order.setCreatedBy(currentUser);

        List<OrderItem> orderItems = quotation.getItems().stream()
                .map(qItem -> {
                    OrderItem oItem = new OrderItem();
                    oItem.setOrder(order);
                    oItem.setProduct(qItem.getProduct());
                    oItem.setQuantity(qItem.getQuantity());
                    oItem.setUnitPrice(qItem.getUnitPrice());
                    oItem.setDiscountPercentage(qItem.getDiscountPercentage());
                    oItem.setLineTotal(qItem.getLineTotal());
                    oItem.setBarcode(qItem.getBarcode() != null ? qItem.getBarcode() : (qItem.getProduct() != null ? qItem.getProduct().getBarcode() : null));
                    oItem.setHsnCode(qItem.getHsnCode() != null ? qItem.getHsnCode() : (qItem.getProduct() != null ? qItem.getProduct().getHsnCode() : null));
                    oItem.setGstRate(qItem.getGstRate() != null ? qItem.getGstRate() : (qItem.getProduct() != null ? qItem.getProduct().getGstRate() : null));
                    return oItem;
                }).collect(Collectors.toList());
        order.setItems(orderItems);
        // Recalculate from the copied primitive values so headers cannot retain
        // a total that disagrees with converted line items.
        orderItems.forEach(OrderItem::calculateLineTotal);
        order.calculateTotal();

        // Update quotation status
        quotation.setStatus(Quotation.QuotationStatus.CONVERTED);
        quotationRepository.save(quotation);

        Order savedOrder = orderRepository.save(order);

        auditService.logEvent("CONVERT_FROM_QUOTATION", "ORDER", savedOrder.getId(),
                "Converted quotation " + quotation.getQuotationNumber() + " into order " + savedOrder.getOrderNumber());
        discountResolutionService.auditOverrides(auditService, "ORDER", savedOrder.getId(), discountOverrides);

        evictDashboard(storeId);
        return orderMapper.toDTO(savedOrder);
    }

    @Override
    public OrderDTO updateOrder(Long id, OrderDTO orderDTO) {
        Order existingOrder = lockedOrder(id);

        accessControlService.requireOrderAccess(existingOrder);
        financialConsistency.requireConsistent(existingOrder);

        if (existingOrder.getStatus() == Order.OrderStatus.CANCELLED) {
            throw new IllegalArgumentException("Cannot update a cancelled order");
        }
        if (existingOrder.getStatus() == Order.OrderStatus.DELIVERED) {
            throw new IllegalArgumentException("Cannot update a delivered order");
        }
        if (existingOrder.getReturnedTotal() != null && existingOrder.getReturnedTotal().signum() > 0) {
            throw new IllegalArgumentException("Cannot edit items on an order with recorded returns. Process returns or payments instead.");
        }

        validateOrderDTO(orderDTO);
        User currentUser = accessControlService.currentUser();
        Long customerId = orderDTO.getCustomerId() != null
                ? orderDTO.getCustomerId()
                : existingOrder.getCustomer().getId();
        LocalDate orderDate = orderDTO.getOrderDate() != null ? orderDTO.getOrderDate() : existingOrder.getOrderDate();
        List<DiscountResolutionService.DiscountCapOverride> discountOverrides = discountResolutionService.validateDiscounts(
                TenantContext.requireStoreId(), customerId, orderDate, discountLines(orderDTO.getItems()), currentUser);
        Map<Long, Integer> previousReservation = reservation(existingOrder);

        orderMapper.updateEntity(existingOrder, orderDTO);

        if (orderDTO.getStatus() != null && !orderDTO.getStatus().equals(existingOrder.getStatus().name())) {
            Order.OrderStatus newStatus = parseOrderStatus(orderDTO.getStatus());
            OrderStateValidator.validateRoleTransition(accessControlService.currentUser(), newStatus);
            OrderStateValidator.validateTransition(existingOrder.getStatus(), newStatus, existingOrder.derivedPaymentStatus(), existingOrder.getPaidAmount());
            existingOrder.setStatus(newStatus);
        }

        if (orderDTO.getItems() != null) {
            existingOrder.getItems().clear();
            List<OrderItem> updatedItems = orderDTO.getItems().stream()
                    .map(itemDTO -> orderMapper.toItemEntity(itemDTO, existingOrder))
                    .collect(Collectors.toList());
            existingOrder.getItems().addAll(updatedItems);
        }

        existingOrder.calculateTotal();
        financialConsistency.requirePayableTotal(existingOrder.getTotal(), existingOrder.getPaidAmount());
        inventoryService.changeReservation(previousReservation, reservation(existingOrder));
        Order updatedOrder = orderRepository.save(existingOrder);

        auditService.logEvent("UPDATE", "ORDER", updatedOrder.getId(),
                "Updated order " + updatedOrder.getOrderNumber() + " (total Rs. " + updatedOrder.getTotal() + ")");
        discountResolutionService.auditOverrides(auditService, "ORDER", updatedOrder.getId(), discountOverrides);

        evictDashboard(updatedOrder.getStoreId());
        return orderMapper.toDTO(updatedOrder);
    }

    @Override
    public OrderDTO getOrderById(Long id) {
        Long storeId = TenantContext.requireStoreId();
        Order order = orderRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + id));
        accessControlService.requireOrderAccess(order);
        return orderMapper.toDTO(order);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<OrderDTO> getAllOrders(Pageable pageable) {
        Long storeId = TenantContext.requireStoreId();
        User currentUser = accessControlService.currentUser();
        Page<Order> page = accessControlService.isSales(currentUser)
                ? orderRepository.findByStoreIdAndCreatedByUsername(storeId, currentUser.getUsername(), pageable)
                : orderRepository.findByStoreId(storeId, pageable);
        Map<Long, List<OrderItem>> itemsByOrderId = batchLoadOrderItems(page.getContent());
        return page.map(order -> orderMapper.toDTO(order, itemsByOrderId.getOrDefault(order.getId(), List.of())));
    }

    private Map<Long, List<OrderItem>> batchLoadOrderItems(List<Order> orders) {
        if (orders == null || orders.isEmpty()) {
            return Map.of();
        }
        List<Long> orderIds = orders.stream().map(Order::getId).toList();
        return orderRepository.findItemsWithProductByOrderIds(orderIds).stream()
                .collect(Collectors.groupingBy(item -> item.getOrder().getId()));
    }

    @Override
    public void deleteOrder(Long id) {
        Order order = lockedOrder(id);
        accessControlService.requireOrderAccess(order);
        financialConsistency.requireConsistent(order);
        if (order.getPaidAmount().signum() > 0) {
            throw new com.sanitaryware.crm.exception.ConflictException("Reverse recorded payments before deleting this order.");
        }

        if (reservesStock(order.getStatus())) {
            throw new com.sanitaryware.crm.exception.ConflictException("Cannot delete an order with reserved stock. Cancel it first to restore stock.");
        }

        revertLinkedQuotationOnDelete(order);
        orderRepository.deleteById(id);

        auditService.logEvent("DELETE", "ORDER", id,
                "Deleted order " + order.getOrderNumber());
        evictDashboard(order.getStoreId());
    }

    @Override
    public OrderDTO updateStatus(Long id, String statusString) {
        Order order = lockedOrder(id);
        accessControlService.requireOrderAccess(order);
        financialConsistency.requireConsistent(order);
        
        Order.OrderStatus newStatus = parseOrderStatus(statusString);
        OrderStateValidator.validateRoleTransition(accessControlService.currentUser(), newStatus);
        OrderStateValidator.validateTransition(order.getStatus(), newStatus, order.derivedPaymentStatus(), order.getPaidAmount());

        Map<Long, Integer> previous = reservation(order);
        order.setStatus(newStatus);
        inventoryService.changeReservation(previous, reservation(order));
        order.calculateBalance();
        Order saved = orderRepository.save(order);

        auditService.logEvent("STATUS_CHANGE", "ORDER", id,
                "Changed status of order " + order.getOrderNumber() + " to " + newStatus);

        evictDashboard(saved.getStoreId());
        return orderMapper.toDTO(saved);
    }

    @Override
    public OrderDTO updatePaymentStatus(Long id, String paymentStatus) {
        Order order = lockedOrder(id);
        accessControlService.requireOrderAccess(order);
        financialConsistency.requireConsistent(order);
        if (paymentStatus == null || Order.PaymentStatus.valueOf(paymentStatus.toUpperCase()) != order.derivedPaymentStatus()) {
            throw new com.sanitaryware.crm.exception.ConflictException("Payment status is calculated from recorded receipts. Record or reverse a payment instead.");
        }
        order.calculateBalance();
        Order saved = orderRepository.save(order);

        auditService.logEvent("PAYMENT_STATUS_CHANGE", "ORDER", id,
                "Changed payment status of order " + order.getOrderNumber() + " to " + paymentStatus);

        evictDashboard(saved.getStoreId());
        return orderMapper.toDTO(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderDTO> getOrdersByCustomer(Long customerId) {
        Long storeId = TenantContext.requireStoreId();
        User currentUser = accessControlService.currentUser();
        List<Order> orders = accessControlService.isSales(currentUser)
                ? orderRepository.findByStoreIdAndCustomerIdAndCreatedByUsername(storeId, customerId, currentUser.getUsername())
                : orderRepository.findByStoreIdAndCustomerId(storeId, customerId);
        Map<Long, List<OrderItem>> itemsByOrderId = batchLoadOrderItems(orders);
        return orders.stream()
                .map(order -> orderMapper.toDTO(order, itemsByOrderId.getOrDefault(order.getId(), List.of())))
                .collect(Collectors.toList());
    }

    private Order.OrderStatus parseOrderStatus(String status) {
        try {
            return Order.OrderStatus.valueOf(status.toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid order status: " + status);
        }
    }

    @Override
    public String generateOrderNumber() {
        Long storeId = TenantContext.requireStoreId();
        LocalDateTime now = LocalDateTime.now();
        String prefix = "ORD-" + now.format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        for (int attempts = 0; attempts < 10; attempts++) {
            String random = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
            String candidate = prefix + "-" + random;
            if (orderRepository.findByOrderNumberAndStoreId(candidate, storeId).isEmpty()) {
                return candidate;
            }
        }
        return prefix + "-" + now.format(DateTimeFormatter.ofPattern("HHmmssSSS"));
    }

    // Every fulfillment status holds stock until the order returns to pending or is cancelled.
    private boolean reservesStock(Order.OrderStatus status) {
        return status != Order.OrderStatus.PENDING && status != Order.OrderStatus.CANCELLED;
    }

    private Map<Long, Integer> reservation(Order order) {
        return reservesStock(order.getStatus()) ? inventoryService.quantities(order.getItems()) : Map.of();
    }

    private void revertLinkedQuotationOnDelete(Order order) {
        Quotation linkedQuotation = order.getQuotation();
        if (linkedQuotation == null) {
            return;
        }
        Long storeId = order.getStoreId() != null ? order.getStoreId() : TenantContext.requireStoreId();
        Quotation quotation = linkedQuotation.getId() != null
                ? quotationRepository.findByIdAndStoreIdForUpdate(linkedQuotation.getId(), storeId).orElse(linkedQuotation)
                : linkedQuotation;
        if (quotation.getStatus() == Quotation.QuotationStatus.CONVERTED) {
            Quotation.QuotationStatus revertedStatus =
                    (quotation.getValidUntil() != null && quotation.getValidUntil().isBefore(LocalDate.now()))
                            ? Quotation.QuotationStatus.EXPIRED
                            : Quotation.QuotationStatus.ACCEPTED;
            quotation.setStatus(revertedStatus);
            quotationRepository.save(quotation);
        }
    }

    private Order lockedOrder(Long id) {
        Long storeId = TenantContext.requireStoreId();
        Order order = orderRepository.findByIdAndStoreIdForUpdate(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + id));
        entityManager.refresh(order, jakarta.persistence.LockModeType.PESSIMISTIC_WRITE);
        return order;
    }
    @Override
    @Transactional(readOnly = true)
    public byte[] getOrderInvoicePdf(Long id) {
        Long storeId = TenantContext.requireStoreId();
        Order order = orderRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + id));
        accessControlService.requireOrderAccess(order);
        return pdfGeneratorService.generateOrderInvoicePdf(order);
    }

    private void validateOrderDTO(OrderDTO orderDTO) {
        if (orderDTO.getDeliveryDate() != null && orderDTO.getOrderDate() != null) {
            if (orderDTO.getDeliveryDate().isBefore(orderDTO.getOrderDate())) {
                throw new IllegalArgumentException("Expected delivery date cannot precede order date");
            }
        }
        if (orderDTO.getItems() == null || orderDTO.getItems().isEmpty()) {
            throw new IllegalArgumentException("Order must have at least one line item");
        }
        if (orderDTO.getDiscount() != null && orderDTO.getDiscount().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Order discount cannot be negative");
        }
        for (OrderDTO.OrderItemDTO item : orderDTO.getItems()) {
            if (item.getQuantity() != null && item.getQuantity() < 1) {
                throw new IllegalArgumentException("Quantity must be at least 1");
            }
            if (item.getDiscountPercentage() != null) {
                if (item.getDiscountPercentage().compareTo(BigDecimal.ZERO) < 0
                        || item.getDiscountPercentage().compareTo(BigDecimal.valueOf(100)) > 0) {
                    throw new IllegalArgumentException("Discount percentage must be between 0 and 100");
                }
            }
        }
    }

    private List<DiscountResolutionService.DiscountLine> discountLines(List<OrderDTO.OrderItemDTO> items) {
        if (items == null) return List.of();
        return items.stream()
                .map(item -> new DiscountResolutionService.DiscountLine(item.getProductId(), item.getDiscountPercentage()))
                .collect(Collectors.toList());
    }
}

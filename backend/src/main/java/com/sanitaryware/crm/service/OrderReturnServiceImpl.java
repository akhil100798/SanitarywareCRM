package com.sanitaryware.crm.service;

import com.sanitaryware.crm.config.StoreCacheEvictor;
import com.sanitaryware.crm.dto.CreateOrderReturnRequest;
import com.sanitaryware.crm.dto.OrderReturnDTO;
import com.sanitaryware.crm.entity.*;
import com.sanitaryware.crm.exception.BusinessValidationException;
import com.sanitaryware.crm.exception.ResourceNotFoundException;
import com.sanitaryware.crm.repository.OrderRepository;
import com.sanitaryware.crm.repository.OrderReturnRepository;
import com.sanitaryware.crm.security.TenantContext;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(isolation = Isolation.READ_COMMITTED)
public class OrderReturnServiceImpl implements OrderReturnService {

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final OrderRepository orderRepository;
    private final OrderReturnRepository orderReturnRepository;
    private final AccessControlService accessControlService;
    private final FinancialConsistencyService financialConsistency;
    private final InventoryService inventoryService;
    private final AuditService auditService;

    @Autowired(required = false)
    private StoreCacheEvictor storeCacheEvictor;

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public OrderReturnDTO processReturn(Long orderId, CreateOrderReturnRequest request) {
        if (request == null || request.getItems() == null || request.getItems().isEmpty()) {
            throw new BusinessValidationException("At least one item to return is required");
        }

        Long storeId = TenantContext.requireStoreId();
        Order order = orderRepository.findByIdAndStoreIdForUpdate(orderId, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        entityManager.refresh(order, LockModeType.PESSIMISTIC_WRITE);

        accessControlService.requireOrderAccess(order);
        financialConsistency.requireConsistent(order);

        if (order.getStatus() == Order.OrderStatus.CANCELLED) {
            throw new BusinessValidationException("Cannot process item returns on a cancelled order");
        }

        Map<Long, OrderItem> itemById = order.getItems().stream()
                .collect(Collectors.toMap(OrderItem::getId, item -> item));

        Map<Long, Integer> requestedQtyByItemId = new LinkedHashMap<>();
        for (CreateOrderReturnRequest.ReturnItemRequest line : request.getItems()) {
            if (line.getOrderItemId() == null) {
                throw new BusinessValidationException("Each return line requires orderItemId");
            }
            if (line.getQuantity() == null || line.getQuantity() < 1) {
                throw new BusinessValidationException("Return quantity must be at least 1");
            }
            requestedQtyByItemId.merge(line.getOrderItemId(), line.getQuantity(), Integer::sum);
        }

        BigDecimal beforeSubtotal = zeroIfNull(order.getSubtotal());
        BigDecimal beforeTaxAmount = zeroIfNull(order.getTaxAmount());
        BigDecimal beforeDiscount = zeroIfNull(order.getDiscount());
        BigDecimal beforeTotal = zeroIfNull(order.getTotal());
        BigDecimal beforePaid = zeroIfNull(order.getPaidAmount());

        OrderReturn orderReturn = new OrderReturn();
        orderReturn.setStoreId(storeId);
        orderReturn.setOrder(order);
        orderReturn.setReturnNumber(generateReturnNumber(storeId));
        orderReturn.setReturnDate(request.getReturnDate() != null ? request.getReturnDate() : LocalDate.now());
        orderReturn.setReason(request.getReason());
        orderReturn.setNotes(request.getNotes());
        orderReturn.setCreatedBy(accessControlService.currentUser());

        boolean shouldRestock = !Boolean.FALSE.equals(request.getRestock()) && reservesStock(order.getStatus());
        orderReturn.setRestocked(shouldRestock);

        Map<Long, Integer> restockDeltas = new TreeMap<>();
        List<OrderReturnItem> returnItems = new ArrayList<>();

        for (Map.Entry<Long, Integer> entry : requestedQtyByItemId.entrySet()) {
            Long orderItemId = entry.getKey();
            int returnQty = entry.getValue();

            OrderItem orderItem = itemById.get(orderItemId);
            if (orderItem == null) {
                throw new BusinessValidationException("Order item " + orderItemId + " does not belong to this order");
            }

            int activeQty = orderItem.getQuantity() != null ? orderItem.getQuantity() : 0;
            if (returnQty > activeQty) {
                throw new BusinessValidationException(
                        "Cannot return " + returnQty + " units of " + orderItem.getProduct().getName()
                                + ". Only " + activeQty + " unit(s) remain returnable."
                );
            }

            BigDecimal oldLineTotal = zeroIfNull(orderItem.getLineTotal());
            orderItem.setQuantity(activeQty - returnQty);
            orderItem.setReturnedQuantity((orderItem.getReturnedQuantity() != null ? orderItem.getReturnedQuantity() : 0) + returnQty);
            orderItem.calculateLineTotal();
            BigDecimal newLineTotal = zeroIfNull(orderItem.getLineTotal());
            BigDecimal returnedLineTotal = oldLineTotal.subtract(newLineTotal);

            OrderReturnItem ori = new OrderReturnItem();
            ori.setOrderReturn(orderReturn);
            ori.setOrderItem(orderItem);
            ori.setProduct(orderItem.getProduct());
            ori.setQuantity(returnQty);
            ori.setUnitPrice(zeroIfNull(orderItem.getUnitPrice()));
            ori.setDiscountPercentage(zeroIfNull(orderItem.getDiscountPercentage()));
            ori.setLineTotal(returnedLineTotal);
            returnItems.add(ori);

            if (shouldRestock && orderItem.getProduct() != null && orderItem.getProduct().getId() != null) {
                restockDeltas.merge(orderItem.getProduct().getId(), returnQty, Integer::sum);
            }
        }

        // Proportionally adjust flat extra order discount so customer keeps the proportional discount
        // only on items retained, and returning 100% of items clears the extra discount cleanly.
        BigDecimal newSubtotal = order.getItems().stream()
                .map(i -> zeroIfNull(i.getLineTotal()))
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (beforeDiscount.signum() > 0) {
            if (newSubtotal.signum() == 0 || beforeSubtotal.signum() == 0) {
                order.setDiscount(BigDecimal.ZERO);
            } else {
                BigDecimal scaledDiscount = beforeDiscount
                        .multiply(newSubtotal)
                        .divide(beforeSubtotal, 2, RoundingMode.HALF_UP);
                order.setDiscount(scaledDiscount);
            }
        }

        order.calculateTotal();

        BigDecimal returnedSubtotal = beforeSubtotal.subtract(zeroIfNull(order.getSubtotal()));
        BigDecimal returnedTaxAmount = beforeTaxAmount.subtract(zeroIfNull(order.getTaxAmount()));
        BigDecimal returnedDiscountAmount = beforeDiscount.subtract(zeroIfNull(order.getDiscount()));
        BigDecimal returnedTotal = beforeTotal.subtract(zeroIfNull(order.getTotal()));

        BigDecimal overpaid = beforePaid.subtract(zeroIfNull(order.getTotal()));
        BigDecimal refundAmount = overpaid.signum() > 0 ? overpaid : BigDecimal.ZERO;

        Payment.PaymentMethod refundMethod = null;
        if (refundAmount.signum() > 0) {
            refundMethod = parseRefundMethod(request.getRefundMethod());
            order.setPaidAmount(beforePaid.subtract(refundAmount));
            order.setRefundedAmount(zeroIfNull(order.getRefundedAmount()).add(refundAmount));
        }

        order.setReturnedTotal(zeroIfNull(order.getReturnedTotal()).add(returnedTotal));
        order.calculateBalance();

        if (shouldRestock && !restockDeltas.isEmpty()) {
            inventoryService.changeStock(restockDeltas);
        }

        orderReturn.setItems(returnItems);
        orderReturn.setReturnedSubtotal(returnedSubtotal);
        orderReturn.setReturnedTaxAmount(returnedTaxAmount);
        orderReturn.setReturnedDiscountAmount(returnedDiscountAmount);
        orderReturn.setReturnedTotal(returnedTotal);
        orderReturn.setRefundAmount(refundAmount);
        orderReturn.setRefundMethod(refundMethod);

        OrderReturn savedReturn = orderReturnRepository.saveAndFlush(orderReturn);
        orderRepository.saveAndFlush(order);

        financialConsistency.requireConsistent(order);

        String refundSummary = (refundAmount != null && refundAmount.signum() > 0)
                ? "refund Rs. " + refundAmount
                : "balance adjusted (no cash refund)";
        auditService.logEvent("RETURN", "ORDER", order.getId(),
                "Processed return " + savedReturn.getReturnNumber() + " on order " + order.getOrderNumber()
                        + ": returned Rs. " + returnedTotal + ", " + refundSummary
                        + ", new total Rs. " + order.getTotal());

        if (storeCacheEvictor != null) {
            storeCacheEvictor.evictDashboardStatsForStore(storeId);
        }

        return toDTO(savedReturn, order);
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrderReturnDTO> getReturnsByOrder(Long orderId) {
        Long storeId = TenantContext.requireStoreId();
        Order order = orderRepository.findByIdAndStoreId(orderId, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Order not found with id: " + orderId));
        accessControlService.requireOrderAccess(order);
        return orderReturnRepository.findByStoreIdAndOrderIdOrderByCreatedAtDescIdDesc(storeId, orderId)
                .stream()
                .map(ret -> toDTO(ret, order))
                .collect(Collectors.toList());
    }

    private boolean reservesStock(Order.OrderStatus status) {
        return status != Order.OrderStatus.PENDING && status != Order.OrderStatus.CANCELLED;
    }

    private Payment.PaymentMethod parseRefundMethod(String method) {
        if (method == null || method.isBlank()) {
            return Payment.PaymentMethod.CASH;
        }
        try {
            return Payment.PaymentMethod.valueOf(method.trim().toUpperCase());
        } catch (IllegalArgumentException ex) {
            throw new BusinessValidationException("Invalid refund method: " + method);
        }
    }

    private String generateReturnNumber(Long storeId) {
        LocalDateTime now = LocalDateTime.now();
        String prefix = "RET-" + now.format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        for (int attempt = 0; attempt < 10; attempt++) {
            String candidate = prefix + "-" + String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
            if (orderReturnRepository.findByReturnNumberAndStoreId(candidate, storeId).isEmpty()) {
                return candidate;
            }
        }
        return prefix + "-" + now.format(DateTimeFormatter.ofPattern("HHmmssSSS"));
    }

    private BigDecimal zeroIfNull(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    private OrderReturnDTO toDTO(OrderReturn entity, Order order) {
        OrderReturnDTO dto = new OrderReturnDTO();
        dto.setId(entity.getId());
        dto.setOrderId(order.getId());
        dto.setOrderNumber(order.getOrderNumber());
        dto.setReturnNumber(entity.getReturnNumber());
        dto.setReturnDate(entity.getReturnDate());
        dto.setReason(entity.getReason());
        dto.setReturnedSubtotal(entity.getReturnedSubtotal());
        dto.setReturnedTaxAmount(entity.getReturnedTaxAmount());
        dto.setReturnedDiscountAmount(entity.getReturnedDiscountAmount());
        dto.setReturnedTotal(entity.getReturnedTotal());
        dto.setRefundAmount(entity.getRefundAmount());
        dto.setRefundMethod(entity.getRefundMethod() != null ? entity.getRefundMethod().name() : null);
        dto.setRestocked(entity.getRestocked());
        dto.setNotes(entity.getNotes());
        dto.setCreatedByName(entity.getCreatedBy() != null ? entity.getCreatedBy().getFullName() : null);
        dto.setCreatedAt(entity.getCreatedAt());
        dto.setAdjustedOrderTotal(order.getTotal());
        dto.setAdjustedPaidAmount(order.getPaidAmount());
        dto.setAdjustedBalanceAmount(order.getBalanceAmount());
        dto.setAdjustedPaymentStatus(order.getPaymentStatus().name());
        if (entity.getItems() != null) {
            dto.setItems(entity.getItems().stream().map(item -> {
                OrderReturnDTO.OrderReturnItemDTO iDto = new OrderReturnDTO.OrderReturnItemDTO();
                iDto.setId(item.getId());
                iDto.setOrderItemId(item.getOrderItem() != null ? item.getOrderItem().getId() : null);
                iDto.setProductId(item.getProduct() != null ? item.getProduct().getId() : null);
                iDto.setProductName(item.getProduct() != null ? item.getProduct().getName() : null);
                iDto.setProductSku(item.getProduct() != null ? item.getProduct().getSku() : null);
                iDto.setQuantity(item.getQuantity());
                iDto.setUnitPrice(item.getUnitPrice());
                iDto.setDiscountPercentage(item.getDiscountPercentage());
                iDto.setLineTotal(item.getLineTotal());
                return iDto;
            }).collect(Collectors.toList()));
        }
        return dto;
    }
}

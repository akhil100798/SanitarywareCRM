package com.sanitaryware.crm.mapper;

import com.sanitaryware.crm.dto.OrderDTO;
import com.sanitaryware.crm.entity.Order;
import com.sanitaryware.crm.entity.OrderItem;
import com.sanitaryware.crm.entity.Product;
import com.sanitaryware.crm.exception.ResourceNotFoundException;
import com.sanitaryware.crm.repository.CustomerRepository;
import com.sanitaryware.crm.repository.ProductRepository;
import com.sanitaryware.crm.repository.QuotationRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.stream.Collectors;

@Component
public class OrderMapper {

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private QuotationRepository quotationRepository;

    public OrderDTO toDTO(Order order) {
        if (order == null) return null;
        return toDTO(order, order.getItems());
    }

    public OrderDTO toDTO(Order order, java.util.List<OrderItem> items) {
        if (order == null) return null;

        OrderDTO dto = new OrderDTO();
        dto.setId(order.getId());
        dto.setOrderNumber(order.getOrderNumber());
        dto.setCustomerId(order.getCustomer().getId());
        dto.setCustomerName(order.getCustomer().getName());
        if (order.getQuotation() != null) {
            dto.setQuotationId(order.getQuotation().getId());
            dto.setQuotationNumber(order.getQuotation().getQuotationNumber());
        }
        dto.setCreatedById(order.getCreatedBy().getId());
        dto.setCreatedByName(order.getCreatedBy().getFullName());
        dto.setOrderDate(order.getOrderDate());
        dto.setDeliveryDate(order.getDeliveryDate());
        dto.setStatus(order.getStatus().name());
        dto.setPaymentStatus(order.getPaymentStatus().name());
        dto.setSubtotal(order.getSubtotal());
        dto.setTaxPercentage(order.getTaxPercentage());
        dto.setTaxAmount(order.getTaxAmount());
        dto.setDiscount(order.getDiscount());
        dto.setShippingCharge(order.getShippingCharge());
        dto.setTotal(order.getTotal());
        dto.setPaidAmount(order.getPaidAmount());
        dto.setBalanceAmount(order.getBalanceAmount());
        dto.setReturnedTotal(order.getReturnedTotal());
        dto.setRefundedAmount(order.getRefundedAmount());
        dto.setShippingAddress(order.getShippingAddress());
        dto.setNotes(order.getNotes());
        dto.setBillPadImageUrl(order.getBillPadImageUrl());

        if (items != null) {
            dto.setItems(items.stream()
                    .map(this::toItemDTO)
                    .collect(Collectors.toList()));
        }

        return dto;
    }

    public OrderDTO.OrderItemDTO toItemDTO(OrderItem item) {
        if (item == null) return null;

        OrderDTO.OrderItemDTO dto = new OrderDTO.OrderItemDTO();
        dto.setId(item.getId());
        dto.setProductId(item.getProduct().getId());
        dto.setProductName(item.getProduct().getName());
        dto.setProductSku(item.getProduct().getSku());
        dto.setQuantity(item.getQuantity());
        dto.setUnitPrice(item.getUnitPrice());
        dto.setDiscountPercentage(item.getDiscountPercentage());
        dto.setLineTotal(item.getLineTotal());
        dto.setReturnedQuantity(item.getReturnedQuantity() != null ? item.getReturnedQuantity() : 0);
        dto.setBarcode(item.getBarcode() != null ? item.getBarcode() : item.getProduct().getBarcode());
        dto.setHsnCode(item.getHsnCode() != null ? item.getHsnCode() : item.getProduct().getHsnCode());
        dto.setGstRate(item.getGstRate() != null ? item.getGstRate() : item.getProduct().getGstRate());
        dto.setBinLocation(item.getProduct() != null ? item.getProduct().getBinLocation() : null);
        dto.setStockQuantity(item.getProduct() != null ? item.getProduct().getStockQuantity() : null);
        dto.setNotes(item.getNotes());

        return dto;
    }

    public Order toEntity(OrderDTO dto) {
        if (dto == null) return null;

        Order order = new Order();
        updateEntity(order, dto);
        return order;
    }

    public void updateEntity(Order order, OrderDTO dto) {
        if (dto == null || order == null) return;

        if (dto.getOrderDate() != null) order.setOrderDate(dto.getOrderDate());
        if (dto.getDeliveryDate() != null) order.setDeliveryDate(dto.getDeliveryDate());
        if (dto.getTaxPercentage() != null) order.setTaxPercentage(dto.getTaxPercentage());
        if (dto.getDiscount() != null) order.setDiscount(dto.getDiscount());
        if (dto.getShippingCharge() != null) order.setShippingCharge(dto.getShippingCharge());
        if (dto.getShippingAddress() != null) order.setShippingAddress(dto.getShippingAddress());
        if (dto.getNotes() != null) order.setNotes(dto.getNotes());
        if (dto.getBillPadImageUrl() != null) order.setBillPadImageUrl(dto.getBillPadImageUrl());

        if (dto.getCustomerId() != null) {
            Long storeId = com.sanitaryware.crm.security.TenantContext.requireStoreId();
            order.setCustomer(customerRepository.findByIdAndStoreId(dto.getCustomerId(), storeId)
                    .orElseThrow(() -> new ResourceNotFoundException("Customer not found with id: " + dto.getCustomerId())));
        }

        if (dto.getQuotationId() != null) {
            Long storeId = com.sanitaryware.crm.security.TenantContext.requireStoreId();
            order.setQuotation(quotationRepository.findByIdAndStoreId(dto.getQuotationId(), storeId)
                    .orElseThrow(() -> new ResourceNotFoundException("Quotation not found with id: " + dto.getQuotationId())));
        }
    }

    public OrderItem toItemEntity(OrderDTO.OrderItemDTO dto, Order order) {
        if (dto == null) return null;

        OrderItem item = new OrderItem();
        item.setOrder(order);
        item.setQuantity(dto.getQuantity());
        item.setUnitPrice(dto.getUnitPrice());
        item.setDiscountPercentage(dto.getDiscountPercentage());
        item.setNotes(dto.getNotes());

        if (dto.getProductId() != null) {
            Long storeId = com.sanitaryware.crm.security.TenantContext.requireStoreId();
            Product product = productRepository.findByIdAndStoreId(dto.getProductId(), storeId)
                    .orElseThrow(() -> new ResourceNotFoundException("Product not found with id: " + dto.getProductId()));
            if (!Boolean.TRUE.equals(product.getIsAvailable())) {
                throw new IllegalArgumentException("Product " + product.getName() + " is currently unavailable");
            }
            item.setProduct(product);
            item.setBarcode(dto.getBarcode() != null ? dto.getBarcode() : product.getBarcode());
            item.setHsnCode(dto.getHsnCode() != null ? dto.getHsnCode() : product.getHsnCode());
            item.setGstRate(dto.getGstRate() != null ? dto.getGstRate() : product.getGstRate());
        } else {
            throw new IllegalArgumentException("Order item product is required");
        }

        item.calculateLineTotal();
        return item;
    }
}

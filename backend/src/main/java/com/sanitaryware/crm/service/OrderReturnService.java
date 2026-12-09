package com.sanitaryware.crm.service;

import com.sanitaryware.crm.dto.CreateOrderReturnRequest;
import com.sanitaryware.crm.dto.OrderReturnDTO;

import java.util.List;

public interface OrderReturnService {
    OrderReturnDTO processReturn(Long orderId, CreateOrderReturnRequest request);
    List<OrderReturnDTO> getReturnsByOrder(Long orderId);
}

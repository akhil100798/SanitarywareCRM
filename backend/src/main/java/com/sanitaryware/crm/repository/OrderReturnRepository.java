package com.sanitaryware.crm.repository;

import com.sanitaryware.crm.entity.OrderReturn;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface OrderReturnRepository extends JpaRepository<OrderReturn, Long> {
    List<OrderReturn> findByStoreIdAndOrderIdOrderByCreatedAtDescIdDesc(Long storeId, Long orderId);
    List<OrderReturn> findByOrderId(Long orderId);
    Optional<OrderReturn> findByReturnNumberAndStoreId(String returnNumber, Long storeId);
}

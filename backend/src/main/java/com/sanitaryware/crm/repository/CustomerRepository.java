package com.sanitaryware.crm.repository;

import com.sanitaryware.crm.entity.Customer;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface CustomerRepository extends JpaRepository<Customer, Long> {
    Optional<Customer> findByIdAndStoreId(Long id, Long storeId);
    Optional<Customer> findByEmail(String email);
    Optional<Customer> findByEmailAndStoreId(String email, Long storeId);
    boolean existsByPhoneNumber(String phoneNumber);
    boolean existsByPhoneNumberAndStoreId(String phoneNumber, Long storeId);
    boolean existsByPhoneNumberAndIdNot(String phoneNumber, Long id);
    boolean existsByPhoneNumberAndStoreIdAndIdNot(String phoneNumber, Long storeId, Long id);
    boolean existsByEmail(String email);
    boolean existsByEmailAndStoreId(String email, Long storeId);
    boolean existsByEmailAndIdNot(String email, Long id);
    boolean existsByEmailAndStoreIdAndIdNot(String email, Long storeId, Long id);
    Page<Customer> findByStoreId(Long storeId, Pageable pageable);
    List<Customer> findByStoreId(Long storeId);
    long countByStoreId(Long storeId);
    
    @Query("SELECT c FROM Customer c WHERE " +
           "LOWER(c.name) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\' OR " +
           "LOWER(c.email) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\' OR " +
           "LOWER(c.phoneNumber) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\' OR " +
           "LOWER(COALESCE(c.alternatePhone, '')) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\' OR " +
           "LOWER(COALESCE(c.city, '')) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\' OR " +
           "LOWER(COALESCE(c.company, '')) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\'")
    Page<Customer> searchCustomers(@Param("search") String search, Pageable pageable);

    @Query("SELECT c FROM Customer c WHERE c.storeId = :storeId AND (" +
           "LOWER(c.name) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\' OR " +
           "LOWER(c.email) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\' OR " +
           "LOWER(c.phoneNumber) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\' OR " +
           "LOWER(COALESCE(c.alternatePhone, '')) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\' OR " +
           "LOWER(COALESCE(c.city, '')) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\' OR " +
           "LOWER(COALESCE(c.company, '')) LIKE LOWER(CONCAT('%', :search, '%')) ESCAPE '\\')")
    Page<Customer> searchCustomersByStoreId(@Param("search") String search, @Param("storeId") Long storeId, Pageable pageable);
    
    List<Customer> findByIsActiveTrue();
    List<Customer> findByStoreIdAndIsActiveTrue(Long storeId);
    Page<Customer> findByCustomerType(Customer.CustomerType customerType, Pageable pageable);
    Page<Customer> findByStoreIdAndCustomerType(Long storeId, Customer.CustomerType customerType, Pageable pageable);
}

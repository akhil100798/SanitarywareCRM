package com.sanitaryware.crm.service;

import com.sanitaryware.crm.config.StoreCacheEvictor;
import com.sanitaryware.crm.dto.CustomerDTO;
import com.sanitaryware.crm.entity.Customer;
import com.sanitaryware.crm.entity.Customer.CustomerType;
import com.sanitaryware.crm.exception.ConflictException;
import com.sanitaryware.crm.exception.ResourceNotFoundException;
import com.sanitaryware.crm.mapper.CustomerMapper;
import com.sanitaryware.crm.repository.CustomerRepository;
import com.sanitaryware.crm.security.TenantContext;
import com.sanitaryware.crm.util.PhoneUtil;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Propagation;

import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class CustomerServiceImpl implements CustomerService {

    private final CustomerRepository customerRepository;
    private final AuditService auditService;

    @Autowired(required = false)
    private StoreCacheEvictor storeCacheEvictor;

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public CustomerDTO createCustomer(CustomerDTO customerDTO) {
        Long storeId = TenantContext.requireStoreId();
        normalizeAndValidate(customerDTO, null, storeId);
        Customer customer = CustomerMapper.toEntity(customerDTO);
        customer.setStoreId(storeId);
        Customer savedCustomer = customerRepository.save(customer);

        auditService.logEvent("CREATE", "CUSTOMER", savedCustomer.getId(),
                "Created customer " + savedCustomer.getName() + " (" + savedCustomer.getPhoneNumber() + ")");

        evictDashboard(storeId);
        return CustomerMapper.toDTO(savedCustomer);
    }

    @Override
    public CustomerDTO updateCustomer(Long id, CustomerDTO customerDTO) {
        Long storeId = TenantContext.requireStoreId();
        Customer customer = customerRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found with id: " + id));

        normalizeAndValidate(customerDTO, id, storeId);
        CustomerMapper.updateEntity(customer, customerDTO);
        Customer updatedCustomer = customerRepository.save(customer);

        auditService.logEvent("UPDATE", "CUSTOMER", updatedCustomer.getId(),
                "Updated customer " + updatedCustomer.getName() + " (" + updatedCustomer.getPhoneNumber() + ")");

        evictDashboard(storeId);
        return CustomerMapper.toDTO(updatedCustomer);
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerDTO getCustomerById(Long id) {
        Long storeId = TenantContext.requireStoreId();
        Customer customer = customerRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found with id: " + id));
        return CustomerMapper.toDTO(customer);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CustomerDTO> getAllCustomers(Pageable pageable) {
        Long storeId = TenantContext.requireStoreId();
        return customerRepository.findByStoreId(storeId, pageable)
                .map(CustomerMapper::toDTO);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CustomerDTO> searchCustomers(String search, Pageable pageable) {
        Long storeId = TenantContext.requireStoreId();
        String sanitized = search != null ? search.trim() : "";
        if (sanitized.length() > 50) sanitized = sanitized.substring(0, 50);
        sanitized = sanitized.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return customerRepository.searchCustomersByStoreId(sanitized, storeId, pageable)
                .map(CustomerMapper::toDTO);
    }

    @Override
    public void deleteCustomer(Long id) {
        Long storeId = TenantContext.requireStoreId();
        Customer customer = customerRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer not found with id: " + id));
        customer.setIsActive(false);
        customerRepository.save(customer);

        auditService.logEvent("DEACTIVATE", "CUSTOMER", id,
                "Deactivated customer " + customer.getName() + " (" + customer.getPhoneNumber() + ")");
        evictDashboard(storeId);
    }

    private void evictDashboard(Long storeId) {
        if (storeCacheEvictor != null) {
            storeCacheEvictor.evictDashboardStatsForStore(storeId);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<CustomerDTO> getActiveCustomers() {
        Long storeId = TenantContext.requireStoreId();
        return customerRepository.findByStoreIdAndIsActiveTrue(storeId).stream()
                .map(CustomerMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public Page<CustomerDTO> getCustomersByType(CustomerType type, Pageable pageable) {
        Long storeId = TenantContext.requireStoreId();
        return customerRepository.findByStoreIdAndCustomerType(storeId, type, pageable)
                .map(CustomerMapper::toDTO);
    }

    private void normalizeAndValidate(CustomerDTO customerDTO, Long customerId, Long storeId) {
        if (customerDTO.getName() == null || customerDTO.getName().trim().isEmpty()) {
            throw new IllegalArgumentException("Customer name cannot be blank");
        }
        customerDTO.setName(customerDTO.getName().trim());
        String phoneNumber = PhoneUtil.normalizeAndValidate(customerDTO.getPhoneNumber());

        String email = normalizeEmail(customerDTO.getEmail());
        boolean duplicatePhone = customerId == null
                ? customerRepository.existsByPhoneNumberAndStoreId(phoneNumber, storeId)
                : customerRepository.existsByPhoneNumberAndStoreIdAndIdNot(phoneNumber, storeId, customerId);
        if (duplicatePhone) {
            throw new ConflictException("Phone number already exists");
        }

        boolean duplicateEmail = email != null && (customerId == null
                ? customerRepository.existsByEmailAndStoreId(email, storeId)
                : customerRepository.existsByEmailAndStoreIdAndIdNot(email, storeId, customerId));
        if (duplicateEmail) {
            throw new ConflictException("Email already exists");
        }

        customerDTO.setPhoneNumber(phoneNumber);
        customerDTO.setEmail(email);
        if (customerDTO.getGstNumber() != null && !customerDTO.getGstNumber().isBlank()) {
            String gst = customerDTO.getGstNumber().trim().toUpperCase();
            if (!gst.matches("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z]{1}[1-9A-Z]{1}Z[0-9A-Z]{1}$")) {
                throw new IllegalArgumentException("Invalid GSTIN format: " + gst + ". Must be 15 characters (e.g. 29ABCDE1234F1Z5)");
            }
            customerDTO.setGstNumber(gst);
        }
        if (customerDTO.getCustomerType() == null) {
            customerDTO.setCustomerType(CustomerType.RETAIL);
        }
    }

    private String normalizeEmail(String email) {
        return email == null || email.isBlank() ? null : email.trim();
    }
}

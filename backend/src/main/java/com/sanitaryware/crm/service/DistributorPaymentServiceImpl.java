package com.sanitaryware.crm.service;

import com.sanitaryware.crm.config.StoreCacheEvictor;
import com.sanitaryware.crm.dto.DistributorPaymentDTO;
import com.sanitaryware.crm.entity.Distributor;
import com.sanitaryware.crm.entity.DistributorPayment;
import com.sanitaryware.crm.entity.PurchaseOrder;
import com.sanitaryware.crm.mapper.DistributorPaymentMapper;
import com.sanitaryware.crm.repository.DistributorPaymentRepository;
import com.sanitaryware.crm.repository.DistributorRepository;
import com.sanitaryware.crm.repository.PurchaseOrderRepository;
import com.sanitaryware.crm.repository.UserRepository;
import com.sanitaryware.crm.security.TenantContext;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class DistributorPaymentServiceImpl implements DistributorPaymentService {

    private final DistributorPaymentRepository paymentRepository;
    private final PurchaseOrderRepository purchaseOrderRepository;
    private final DistributorRepository distributorRepository;
    private final UserRepository userRepository;
    private final DistributorPaymentMapper paymentMapper;
    private final AuditService auditService;
    private final PurchaseOrderLockService locks;
    private final FinancialConsistencyService financialConsistency;
    private final PaymentIdempotencyService idempotency;

    @Autowired(required = false)
    private StoreCacheEvictor storeCacheEvictor;

    private void evictDashboard(Long storeId) {
        if (storeCacheEvictor != null) {
            storeCacheEvictor.evictDashboardStatsForStore(storeId);
        }
    }

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    @Override
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public DistributorPaymentDTO createPayment(DistributorPaymentDTO dto) {
        return createPayment(dto, null);
    }

    @Override
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public DistributorPaymentDTO createPayment(DistributorPaymentDTO dto, String key) {
        if (dto.getAmount() == null || dto.getAmount().signum() <= 0) {
            throw new com.sanitaryware.crm.exception.BusinessValidationException("Payment amount must be greater than zero");
        }
        try {
            dto.getAmount().setScale(2, java.math.RoundingMode.UNNECESSARY);
        } catch (ArithmeticException ex) {
            throw new com.sanitaryware.crm.exception.BusinessValidationException("Payment amounts must have at most two decimal places");
        }
        if (dto.getPaymentMethod() == null) throw new com.sanitaryware.crm.exception.BusinessValidationException("Payment method is required");
        DistributorPayment.PaymentMethod method = DistributorPayment.PaymentMethod.valueOf(dto.getPaymentMethod().toUpperCase(java.util.Locale.ROOT));
        PurchaseOrder po = dto.getPurchaseOrderId() == null ? null : locks.purchaseOrder(dto.getPurchaseOrderId(), null);
        Distributor distributor = po == null ? locks.distributor(dto.getDistributorId()) : po.getDistributor();
        if (po != null && dto.getDistributorId() != null && !dto.getDistributorId().equals(distributor.getId())) {
            throw new com.sanitaryware.crm.exception.BusinessValidationException("The selected supplier does not own this purchase order");
        }
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        com.sanitaryware.crm.entity.User actor = userRepository.findByUsername(username)
                .orElseThrow(() -> new com.sanitaryware.crm.exception.ResourceNotFoundException("User not found"));
        Long storeId = TenantContext.requireStoreId();
        String fingerprint = key == null ? null : idempotency.fingerprint(dto.getPurchaseOrderId(), dto.getDistributorId(),
                dto.getAmount().stripTrailingZeros().toPlainString(), dto.getPaymentDate(), method, dto.getReferenceNumber(), dto.getNotes());
        if (key != null) {
            var replay = idempotency.replay(actor.getId(), "SUPPLIER_PAYMENT", key, fingerprint,
                    DistributorPaymentDTO.class, paymentId -> paymentRepository.existsByIdAndStoreId(paymentId, storeId));
            if (replay.isPresent()) return replay.get();
        }
        DistributorPayment payment = paymentMapper.toEntity(dto);
        payment.setStoreId(storeId);
        payment.setPurchaseOrder(po);
        payment.setDistributor(distributor);
        payment.setPaidBy(actor);
        payment.setPaymentMethod(method);
        payment.setPaymentNumber(generatePaymentNumber());
        if (payment.getPaymentDate() == null) payment.setPaymentDate(LocalDate.now());
        if (po != null) {
            financialConsistency.requireConsistent(po);
            if (po.getStatus() == PurchaseOrder.POStatus.CANCELLED) {
                throw new com.sanitaryware.crm.exception.BusinessValidationException("Cannot record payment for a cancelled Purchase Order");
            }
            // Validate and update PO balance
            if (po.getBalanceAmount().compareTo(payment.getAmount()) < 0) {
                throw new com.sanitaryware.crm.exception.BusinessValidationException("Payment amount INR " + payment.getAmount() + " exceeds the PO balance INR " + po.getBalanceAmount());
            }
            po.setPaidAmount(po.getPaidAmount().add(payment.getAmount()));
            po.calculateBalance();
            purchaseOrderRepository.save(po);

        } else if (distributor.getOutstandingBalance() != null && payment.getAmount().compareTo(distributor.getOutstandingBalance()) > 0) {
            throw new com.sanitaryware.crm.exception.BusinessValidationException("Payment amount exceeds outstanding distributor balance");
        }
        // Payments before receipt are supplier advances. Receiving the PO later
        // adds its full liability, not its already-reduced remaining balance.
        distributor.setOutstandingBalance(distributor.getOutstandingBalance().subtract(payment.getAmount()));
        distributorRepository.save(distributor);

        DistributorPayment savedPayment = paymentRepository.save(payment);

        auditService.logEvent("CREATE_DISTRIBUTOR_PAYMENT", "DISTRIBUTOR_PAYMENT", savedPayment.getId(),
                "Recorded payment " + savedPayment.getPaymentNumber() + " of Rs. " + savedPayment.getAmount() + " to distributor "
                        + (savedPayment.getDistributor() != null ? savedPayment.getDistributor().getName() : "N/A"));

        paymentRepository.flush();
        DistributorPaymentDTO response = paymentMapper.toDTO(savedPayment);
        idempotency.remember(actor.getId(), "SUPPLIER_PAYMENT", key, fingerprint, savedPayment.getId(), response);
        evictDashboard(storeId);
        return response;
    }

    @Override
    @Transactional(readOnly = true)
    public DistributorPaymentDTO getPaymentById(Long id) {
        Long storeId = TenantContext.requireStoreId();
        DistributorPayment payment = paymentRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new com.sanitaryware.crm.exception.ResourceNotFoundException("Payment not found with id: " + id));
        return paymentMapper.toDTO(payment);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<DistributorPaymentDTO> getAllPayments(Pageable pageable) {
        Long storeId = TenantContext.requireStoreId();
        return paymentRepository.findByStoreId(storeId, pageable).map(paymentMapper::toDTO);
    }

    @Override
    @Transactional(readOnly = true)
    public List<DistributorPaymentDTO> getPaymentsByPurchaseOrder(Long purchaseOrderId) {
        Long storeId = TenantContext.requireStoreId();
        return paymentRepository.findByStoreIdAndPurchaseOrderId(storeId, purchaseOrderId).stream()
                .map(paymentMapper::toDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public void deletePayment(Long id) {
        Long storeId = TenantContext.requireStoreId();
        DistributorPayment initial = paymentRepository.findByIdAndStoreId(id, storeId)
                .orElseThrow(() -> new com.sanitaryware.crm.exception.ResourceNotFoundException("Payment not found with id: " + id));
        PurchaseOrder po = initial.getPurchaseOrder() == null ? null : locks.purchaseOrder(initial.getPurchaseOrder().getId(), null);
        Distributor distributor = po == null ? locks.distributor(initial.getDistributor().getId()) : po.getDistributor();
        if (po != null) financialConsistency.requireConsistent(po);
        DistributorPayment payment = paymentRepository.findByIdAndStoreIdForUpdate(id, storeId)
                .orElseThrow(() -> new com.sanitaryware.crm.exception.ResourceNotFoundException("Payment not found with id: " + id));
        if (po != null) {
            // Restore PO balance
            po.setPaidAmount(po.getPaidAmount().subtract(payment.getAmount()));
            po.calculateBalance();
            purchaseOrderRepository.save(po);

        }
        distributor.setOutstandingBalance(distributor.getOutstandingBalance().add(payment.getAmount()));
        distributorRepository.save(distributor);

        if (po != null) po.getPayments().removeIf(receipt -> receipt.getId().equals(id));
        paymentRepository.delete(payment);

        auditService.logEvent("DELETE_DISTRIBUTOR_PAYMENT", "DISTRIBUTOR_PAYMENT", id,
                "Deleted distributor payment " + payment.getPaymentNumber() + " of Rs. " + payment.getAmount());
        evictDashboard(storeId);
    }

    @Override
    public String generatePaymentNumber() {
        Long storeId = TenantContext.requireStoreId();
        LocalDateTime now = LocalDateTime.now();
        String prefix = "DPAY-" + now.format(DateTimeFormatter.ofPattern("yyyyMMdd"));
        for (int attempts = 0; attempts < 10; attempts++) {
            String random = String.format("%06d", SECURE_RANDOM.nextInt(1_000_000));
            String candidate = prefix + "-" + random;
            if (paymentRepository.findByPaymentNumberAndStoreId(candidate, storeId).isEmpty()) {
                return candidate;
            }
        }
        return prefix + "-" + now.format(DateTimeFormatter.ofPattern("HHmmssSSS"));
    }
}

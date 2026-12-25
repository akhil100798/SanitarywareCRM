package com.sanitaryware.crm.service.impl;

import com.sanitaryware.crm.dto.GenerateBackToBackPoRequestDTO;
import com.sanitaryware.crm.exception.ResourceNotFoundException;
import com.sanitaryware.crm.repository.DistributorRepository;
import com.sanitaryware.crm.repository.QuotationRepository;
import com.sanitaryware.crm.security.TenantContext;
import com.sanitaryware.crm.service.AuditService;
import com.sanitaryware.crm.service.PurchaseOrderService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BackToBackPoServiceImplTest {

    @Mock
    private QuotationRepository quotationRepository;

    @Mock
    private DistributorRepository distributorRepository;

    @Mock
    private PurchaseOrderService purchaseOrderService;

    @Mock
    private AuditService auditService;

    @InjectMocks
    private BackToBackPoServiceImpl backToBackPoService;

    @Test
    void generatePurchaseOrders_RejectsCrossTenantQuotationId() {
        Long storeBId = 2L;
        Long storeAQuotationId = 99L;

        when(quotationRepository.findByIdAndStoreId(storeAQuotationId, storeBId))
                .thenReturn(Optional.empty());

        GenerateBackToBackPoRequestDTO request = new GenerateBackToBackPoRequestDTO();
        request.setGroups(List.of());

        TenantContext.runWithStore(storeBId, () ->
                assertThrows(ResourceNotFoundException.class,
                        () -> backToBackPoService.generatePurchaseOrders(storeAQuotationId, request))
        );

        verify(quotationRepository).findByIdAndStoreId(storeAQuotationId, storeBId);
        verifyNoInteractions(purchaseOrderService, auditService);
    }
}

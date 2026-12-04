package com.sanitaryware.crm.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;

import com.sanitaryware.crm.service.StoreDiscountRuleService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

@ExtendWith(MockitoExtension.class)
class DiscountRuleControllerTest {
    @Mock private StoreDiscountRuleService service;
    @InjectMocks private DiscountRuleController controller;

    @Test
    void deleteReturnsNoContentAfterDeletingRule() {
        ResponseEntity<Void> response = controller.delete(42L);

        assertEquals(HttpStatus.NO_CONTENT, response.getStatusCode());
        verify(service).delete(42L);
    }
}

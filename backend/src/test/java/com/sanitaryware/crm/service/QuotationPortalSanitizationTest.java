package com.sanitaryware.crm.service;

import com.sanitaryware.crm.dto.QuotationDTO;
import com.sanitaryware.crm.entity.Customer;
import com.sanitaryware.crm.entity.Product;
import com.sanitaryware.crm.entity.Quotation;
import com.sanitaryware.crm.entity.QuotationItem;
import com.sanitaryware.crm.entity.User;
import com.sanitaryware.crm.mapper.QuotationMapper;
import com.sanitaryware.crm.repository.QuotationRepository;
import com.sanitaryware.crm.util.SqlLikeEscaper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class QuotationPortalSanitizationTest {

    @Mock
    private QuotationRepository quotationRepository;

    @Mock
    private QuotationMapper quotationMapper;

    @InjectMocks
    private QuotationServiceImpl quotationService;

    @Test
    void getQuotationByShareTokenStripsInternalIdsAndStockQuantity() {
        Quotation entity = new Quotation();
        entity.setId(10L);
        entity.setStoreId(5L);
        entity.setShareToken("safe-token");

        QuotationDTO.QuotationItemDTO itemDto = new QuotationDTO.QuotationItemDTO();
        itemDto.setProductId(99L);
        itemDto.setProductName("Ceramic Basin");
        itemDto.setQuantity(2);
        itemDto.setUnitPrice(new BigDecimal("500.00"));
        itemDto.setStockQuantity(42);

        QuotationDTO mapped = new QuotationDTO();
        mapped.setId(10L);
        mapped.setCustomerId(77L);
        mapped.setCreatedById(24L);
        mapped.setCreatedByName("Staff Member");
        mapped.setItems(List.of(itemDto));

        when(quotationRepository.findByShareToken("safe-token")).thenReturn(Optional.of(entity));
        when(quotationMapper.toDTO(entity)).thenReturn(mapped);

        QuotationDTO result = quotationService.getQuotationByShareToken("safe-token");

        assertNotNull(result);
        assertNull(result.getCustomerId());
        assertNull(result.getCreatedById());
        assertNull(result.getCreatedByName());
        assertNull(result.getItems().get(0).getStockQuantity());
    }

    @Test
    void sqlLikeEscaperEscapesBackslashPercentAndUnderscore() {
        assertEquals("", SqlLikeEscaper.escapeLike(null));
        assertEquals("100\\%\\_done\\\\now", SqlLikeEscaper.escapeLike("100%_done\\now"));
    }
}

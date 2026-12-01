package com.sanitaryware.crm.dto;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HtmlInputSanitizationTest {

    @Test
    void customerNotesEscapeScriptMarkup() {
        CustomerDTO customer = new CustomerDTO();

        customer.setNotes("<script>alert(1)</script>");

        assertEquals("&lt;script&gt;alert(1)&lt;/script&gt;", customer.getNotes());
    }

    @Test
    void orderNotesAndAddressEscapeScriptMarkup() {
        OrderDTO order = new OrderDTO();

        order.setNotes("<img src=x onerror=alert(1)>");
        order.setShippingAddress("<script>alert(2)</script>");

        assertEquals("&lt;img src=x onerror=alert(1)&gt;", order.getNotes());
        assertEquals("&lt;script&gt;alert(2)&lt;/script&gt;", order.getShippingAddress());
    }
}

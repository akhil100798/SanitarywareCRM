package com.sanitaryware.crm.service;

import com.sanitaryware.crm.dto.WhatsAppMessageResponse;

/**
 * Transport provider abstraction for outbound WhatsApp notifications.
 */
public interface WhatsAppProvider {

    String getProviderName();

    boolean isConfigured();

    WhatsAppMessageResponse send(String recipientE164, String messageText);
}

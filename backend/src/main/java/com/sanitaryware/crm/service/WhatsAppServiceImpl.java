package com.sanitaryware.crm.service;

import com.sanitaryware.crm.dto.WhatsAppMessageResponse;
import com.sanitaryware.crm.entity.NotificationDispatchLog;
import com.sanitaryware.crm.entity.Payment;
import com.sanitaryware.crm.entity.Quotation;
import com.sanitaryware.crm.exception.ResourceNotFoundException;
import com.sanitaryware.crm.repository.NotificationDispatchLogRepository;
import com.sanitaryware.crm.repository.PaymentRepository;
import com.sanitaryware.crm.repository.QuotationRepository;
import com.sanitaryware.crm.security.TenantContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class WhatsAppServiceImpl implements WhatsAppService {

    private final QuotationRepository quotationRepository;
    private final PaymentRepository paymentRepository;
    private final AccessControlService accessControlService;
    private final AuditService auditService;

    @Autowired(required = false)
    private List<WhatsAppProvider> providers;

    @Autowired(required = false)
    private NotificationDispatchLogRepository dispatchLogRepository;

    @Value("${twilio.account.sid:}")
    private String twilioAccountSid;

    @Value("${twilio.auth.token:}")
    private String twilioAuthToken;

    @Value("${twilio.whatsapp.number:}")
    private String twilioWhatsappNumber;

    @Value("${app.frontend.base-url:${app.portal.base-url:http://localhost:5173}}")
    private String portalBaseUrl;

    @Override
    public boolean isConfigured() {
        return resolveActiveProvider().isPresent();
    }

    private Optional<WhatsAppProvider> resolveActiveProvider() {
        if (providers != null) {
            for (WhatsAppProvider provider : providers) {
                if (provider != null && provider.isConfigured()) {
                    return Optional.of(provider);
                }
            }
        }
        if (TwilioWhatsAppProvider.isConfigured(twilioAccountSid, twilioAuthToken, twilioWhatsappNumber)) {
            return Optional.of(new TwilioWhatsAppProvider(twilioAccountSid, twilioAuthToken, twilioWhatsappNumber));
        }
        return Optional.empty();
    }

    @Override
    @Transactional
    public WhatsAppMessageResponse sendQuotation(Long quotationId, String customPhoneNumber) {
        Long storeId = TenantContext.requireStoreId();
        Quotation quotation = quotationRepository.findByIdAndStoreId(quotationId, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Quotation not found with id: " + quotationId));
        accessControlService.requireQuotationAccess(quotation);

        if (quotation.getShareToken() == null || quotation.getShareToken().isBlank()) {
            quotation.setShareToken(UUID.randomUUID().toString());
            quotation = quotationRepository.save(quotation);
        }

        String recipient = resolvePhoneNumber(customPhoneNumber, quotation.getCustomer() != null ? quotation.getCustomer().getPhoneNumber() : null);
        String customerName = quotation.getCustomer() != null ? quotation.getCustomer().getName() : "Customer";
        String portalLink = portalBaseUrl.replaceAll("/+$", "") + "/portal/quotations/" + quotation.getShareToken();

        String messageText = String.format(
                "Hello %s,\n\n" +
                "Here is your quotation %s from Sanitaryware CRM.\n" +
                "Total Amount: Rs. %s\n" +
                "Valid Until: %s\n\n" +
                "You can view your quotation details and download PDF here:\n%s\n\n" +
                "Thank you for choosing us!",
                customerName,
                quotation.getQuotationNumber(),
                quotation.getTotal(),
                quotation.getValidUntil(),
                portalLink
        );

        WhatsAppMessageResponse response = dispatchMessage(
                recipient, messageText, "QUOTATION_SHARE", quotation.getId(), quotation.getQuotationNumber());
        auditService.logEvent("SEND_WHATSAPP_QUOTATION", "QUOTATION", quotation.getId(),
                "Dispatched WhatsApp quotation to " + recipient + " (Status: " + response.getStatus() + ")");
        return response;
    }

    @Override
    @Transactional
    public WhatsAppMessageResponse sendPaymentReceipt(Long paymentId, String customPhoneNumber) {
        Long storeId = TenantContext.requireStoreId();
        Payment payment = paymentRepository.findByIdAndStoreId(paymentId, storeId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment not found with id: " + paymentId));
        accessControlService.requirePaymentAccess(payment);

        String customerPhone = payment.getOrder() != null && payment.getOrder().getCustomer() != null
                ? payment.getOrder().getCustomer().getPhoneNumber() : null;
        String customerName = payment.getOrder() != null && payment.getOrder().getCustomer() != null
                ? payment.getOrder().getCustomer().getName() : "Customer";
        String orderNumber = payment.getOrder() != null ? payment.getOrder().getOrderNumber() : "N/A";
        String balance = payment.getOrder() != null ? payment.getOrder().getBalanceAmount().toString() : "0.00";

        String recipient = resolvePhoneNumber(customPhoneNumber, customerPhone);

        String messageText = String.format(
                "Hello %s,\n\n" +
                "Payment of Rs. %s has been successfully recorded for Order %s.\n" +
                "Receipt Number: %s\n" +
                "Payment Method: %s\n" +
                "Payment Date: %s\n" +
                "Remaining Order Balance: Rs. %s\n\n" +
                "Thank you for your business!\nSanitaryware CRM",
                customerName,
                payment.getAmount(),
                orderNumber,
                payment.getPaymentNumber(),
                payment.getPaymentMethod(),
                payment.getPaymentDate(),
                balance
        );

        WhatsAppMessageResponse response = dispatchMessage(
                recipient, messageText, "PAYMENT_RECEIPT", payment.getId(), payment.getPaymentNumber());
        auditService.logEvent("SEND_WHATSAPP_PAYMENT", "PAYMENT", payment.getId(),
                "Dispatched WhatsApp receipt to " + recipient + " (Status: " + response.getStatus() + ")");
        return response;
    }

    @Override
    public WhatsAppMessageResponse sendMessage(String targetPhone, String messageText) {
        if (targetPhone == null || targetPhone.trim().isEmpty()) {
            throw new IllegalArgumentException("Recipient phone number is required");
        }
        if (messageText == null || messageText.trim().isEmpty()) {
            throw new IllegalArgumentException("Message text cannot be empty");
        }
        return dispatchMessage(normalizePhoneNumber(targetPhone), messageText, "GENERAL", null, null);
    }

    private WhatsAppMessageResponse dispatchMessage(String recipient, String messageText,
                                                  String notificationType, Long refId, String refNumber) {
        Optional<WhatsAppProvider> activeProvider = resolveActiveProvider();
        WhatsAppMessageResponse response;
        if (activeProvider.isEmpty()) {
            String simId = "SIM-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase();
            log.info("WhatsApp providers unconfigured or placeholder. Simulating dispatch to {}: ID={}", recipient, simId);
            response = WhatsAppMessageResponse.builder()
                    .status("SIMULATED")
                    .messageId(simId)
                    .recipient(recipient)
                    .message(messageText)
                    .timestamp(LocalDateTime.now())
                    .detail("WhatsApp provider credentials not configured in environment. Dispatched in simulation mode.")
                    .build();
        } else {
            response = activeProvider.get().send(recipient, messageText);
        }

        persistDispatchLog(recipient, messageText, notificationType, refId, refNumber, response);
        return response;
    }

    private void persistDispatchLog(String recipient, String messageText, String notificationType,
                                    Long refId, String refNumber, WhatsAppMessageResponse response) {
        if (dispatchLogRepository == null || response == null) {
            return;
        }
        try {
            Long storeId = TenantContext.getStoreId();
            dispatchLogRepository.save(NotificationDispatchLog.builder()
                    .storeId(storeId != null ? storeId : 1L)
                    .channel("WHATSAPP")
                    .recipient(recipient)
                    .subject("WhatsApp - " + notificationType)
                    .messageContent(messageText)
                    .notificationType(notificationType)
                    .deliveryStatus(response.getStatus())
                    .errorDetail("SENT".equals(response.getStatus()) ? null : response.getDetail())
                    .referenceId(refId)
                    .referenceNumber(refNumber)
                    .externalMessageId(response.getMessageId())
                    .sentAt("FAILED".equals(response.getStatus()) ? null : response.getTimestamp())
                    .build());
        } catch (Exception ex) {
            log.warn("Could not persist WhatsApp dispatch log: {}", ex.getMessage());
        }
    }

    private String resolvePhoneNumber(String customPhone, String entityPhone) {
        if (customPhone != null && !customPhone.trim().isEmpty()) {
            return normalizePhoneNumber(customPhone);
        }
        if (entityPhone != null && !entityPhone.trim().isEmpty()) {
            return normalizePhoneNumber(entityPhone);
        }
        throw new IllegalArgumentException("Customer does not have a registered phone number and no recipient number was provided.");
    }

    private String normalizePhoneNumber(String raw) {
        String cleaned = raw.replaceAll("[^0-9+]", "");
        if (!cleaned.startsWith("+")) {
            if (cleaned.length() == 10) {
                cleaned = "+91" + cleaned;
            } else {
                cleaned = "+" + cleaned;
            }
        }
        return cleaned;
    }
}

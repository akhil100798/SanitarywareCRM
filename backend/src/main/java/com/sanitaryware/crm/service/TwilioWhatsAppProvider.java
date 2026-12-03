package com.sanitaryware.crm.service;

import com.sanitaryware.crm.dto.WhatsAppMessageResponse;
import com.twilio.Twilio;
import com.twilio.rest.api.v2010.account.Message;
import com.twilio.type.PhoneNumber;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

@Component
@Order(2)
@Slf4j
public class TwilioWhatsAppProvider implements WhatsAppProvider {

    private final String twilioAccountSid;
    private final String twilioAuthToken;
    private final String twilioWhatsappNumber;

    public TwilioWhatsAppProvider(
            @Value("${twilio.account.sid:}") String twilioAccountSid,
            @Value("${twilio.auth.token:}") String twilioAuthToken,
            @Value("${twilio.whatsapp.number:}") String twilioWhatsappNumber) {
        this.twilioAccountSid = twilioAccountSid;
        this.twilioAuthToken = twilioAuthToken;
        this.twilioWhatsappNumber = twilioWhatsappNumber;
    }

    @Override
    public String getProviderName() {
        return "TWILIO";
    }

    @Override
    public boolean isConfigured() {
        return isConfigured(twilioAccountSid, twilioAuthToken, twilioWhatsappNumber);
    }

    public static boolean isConfigured(String sid, String token, String number) {
        return sid != null
                && !sid.trim().isEmpty()
                && !sid.contains("ACxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx")
                && token != null
                && !token.trim().isEmpty()
                && !token.contains("your_twilio_auth_token")
                && number != null
                && !number.trim().isEmpty();
    }

    @Override
    public WhatsAppMessageResponse send(String recipientE164, String messageText) {
        try {
            Twilio.init(twilioAccountSid, twilioAuthToken);

            String formattedTo = recipientE164.startsWith("whatsapp:") ? recipientE164 : "whatsapp:" + recipientE164;
            String formattedFrom = twilioWhatsappNumber.startsWith("whatsapp:")
                    ? twilioWhatsappNumber : "whatsapp:" + twilioWhatsappNumber;

            Message twilioMessage = Message.creator(
                    new PhoneNumber(formattedTo),
                    new PhoneNumber(formattedFrom),
                    messageText
            ).create();

            log.info("Dispatched live WhatsApp message to {} with Twilio SID {}", recipientE164, twilioMessage.getSid());
            return WhatsAppMessageResponse.builder()
                    .status("SENT")
                    .messageId(twilioMessage.getSid())
                    .recipient(recipientE164)
                    .message(messageText)
                    .timestamp(LocalDateTime.now())
                    .detail("Message dispatched successfully via Twilio WhatsApp API")
                    .build();
        } catch (Exception ex) {
            log.error("Failed to send WhatsApp message via Twilio to {}: {}", recipientE164, ex.getMessage(), ex);
            return WhatsAppMessageResponse.builder()
                    .status("FAILED")
                    .recipient(recipientE164)
                    .message(messageText)
                    .timestamp(LocalDateTime.now())
                    .detail("Twilio transmission failed: " + ex.getMessage())
                    .build();
        }
    }
}

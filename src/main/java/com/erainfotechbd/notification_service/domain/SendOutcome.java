package com.erainfotechbd.notification_service.domain;

/** Result of one delivery attempt; produced by the processor, persisted by the writer. */
public record SendOutcome(EmailRecord email, boolean success, String providerMessageId, boolean permanent,
                          String errorCode, String errorMessage) {

    public static SendOutcome sent(EmailRecord e, String providerMessageId) {
        return new SendOutcome(e, true, providerMessageId, false, null, null);
    }

    public static SendOutcome failed(EmailRecord e, boolean permanent, String code, String message) {
        return new SendOutcome(e, false, null, permanent, code, message);
    }
}

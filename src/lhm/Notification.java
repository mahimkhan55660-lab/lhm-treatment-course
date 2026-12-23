package lhm;

/** A message to one client or one practitioner (BR10). */
class Notification {
    private final String recipient;
    private final String message;
    private boolean sent;

    Notification(String recipient, String message) {
        Guard.inv(Guard.hasText(recipient) && Guard.hasText(message),
                "Notification::HasContent");
        this.recipient = recipient;
        this.message = message;
    }

    /** A real system would call an e-mail or SMS service here. */
    void send() { sent = true; }

    String getRecipient() { return recipient; }
    String getMessage() { return message; }
    boolean isSent() { return sent; }
}

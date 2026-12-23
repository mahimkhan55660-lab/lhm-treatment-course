package lhm;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Holds the amounts. Only this class works out the total. */
class CostEstimate {
    private final double baseAmount;
    private double adjustment;      // restart fee and external centre charges
    private double surcharge;       // insurance surcharge
    private double totalAmount;
    private boolean accepted;
    private boolean outdated;

    CostEstimate(double baseAmount) {
        Guard.inv(baseAmount >= 0, "CostEstimate::NonNegativeAmounts");
        this.baseAmount = baseAmount;
        calculateTotal();
    }

    double calculateTotal() {
        totalAmount = baseAmount + adjustment + surcharge;
        return totalAmount;
    }

    void addAdjustment(double amount) {
        Guard.inv(amount >= 0, "CostEstimate::NonNegativeAmounts");
        adjustment += amount;
        calculateTotal();
    }

    /** Sets the surcharge. If the price changes the client must agree again (flow 10a). */
    void applySurcharge(double amount) {
        Guard.inv(amount >= 0, "CostEstimate::NonNegativeAmounts");
        if (Double.compare(amount, surcharge) != 0) accepted = false;
        surcharge = amount;
        calculateTotal();
    }

    void accept() { accepted = true; }
    void reject() { accepted = false; }
    void markOutdated() { outdated = true; accepted = false; }

    double getBaseAmount() { return baseAmount; }
    double getAdjustment() { return adjustment; }
    double getSurcharge() { return surcharge; }
    double getTotalAmount() { return totalAmount; }
    boolean isAccepted() { return accepted; }
    boolean isOutdated() { return outdated; }

    String summary() {
        return String.format(Locale.UK, "base %.2f + fees %.2f + surcharge %.2f = GBP %.2f",
                baseAmount, adjustment, surcharge, totalAmount);
    }
}

/** Bridge "Abstraction": HOW the cost is adjusted. The payment field is the bridge. */
abstract class TreatmentBilling {
    protected PaymentMethod payment;

    TreatmentBilling(PaymentMethod payment) { this.payment = payment; }

    void setPayment(PaymentMethod payment) { this.payment = payment; }
    PaymentMethod getPayment() { return payment; }

    /** The steps are fixed. Each subclass only supplies its own adjustments. */
    final CostEstimate estimateCost(TreatmentCourse tc) {
        CostEstimate e = new CostEstimate(tc.calculateBaseCost());
        applyAdjustments(tc, e);
        e.applySurcharge(payment.getSurcharge(tc.getServiceItems()));
        return e;
    }

    boolean settle(CostEstimate e) { return payment.authorise(e); }

    protected abstract void applyAdjustments(TreatmentCourse tc, CostEstimate e);
}

class StandardBilling extends TreatmentBilling {
    StandardBilling(PaymentMethod payment) { super(payment); }

    @Override
    protected void applyAdjustments(TreatmentCourse tc, CostEstimate e) {
        // no extra fees
    }
}

/** Adds the restart fee (BR7). */
class RestartBilling extends TreatmentBilling {
    static final double RESTART_FEE = 75.0;

    RestartBilling(PaymentMethod payment) { super(payment); }

    @Override
    protected void applyAdjustments(TreatmentCourse tc, CostEstimate e) {
        e.addAdjustment(RESTART_FEE);
    }
}

/** Adds the charges set by other medical centres (BR8). */
class ExternalReferralBilling extends TreatmentBilling {
    record Referral(ServiceItem item, IExternalCentreGateway centre, double charge) { }

    private final List<Referral> referrals = new ArrayList<>();

    ExternalReferralBilling(PaymentMethod payment) { super(payment); }

    void addReferral(ServiceItem item, IExternalCentreGateway centre) {
        double charge = centre.quoteCharge(item);
        Guard.post(charge >= 0, "ExternalReferralBilling::NonNegativeCharge");
        referrals.add(new Referral(item, centre, charge));
    }

    List<Referral> getReferrals() { return List.copyOf(referrals); }

    @Override
    protected void applyAdjustments(TreatmentCourse tc, CostEstimate e) {
        referrals.forEach(r -> e.addAdjustment(r.charge()));
        // a restarted course that is also referred must still pay the restart fee
        if (tc.isRestart()) e.addAdjustment(RestartBilling.RESTART_FEE);
    }
}

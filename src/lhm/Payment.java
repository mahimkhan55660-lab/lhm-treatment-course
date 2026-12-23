package lhm;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Bridge "Implementor": WHO pays (IPaymentMethod in the component diagram). */
interface PaymentMethod {
    boolean authorise(CostEstimate e);
    double getSurcharge(List<ServiceItem> items);
}

class SelfFundedPayment implements PaymentMethod {
    @Override
    public boolean authorise(CostEstimate e) { return e.getTotalAmount() >= 0; }

    @Override
    public double getSurcharge(List<ServiceItem> items) { return 0.0; }
}

class InsurancePayment implements PaymentMethod {
    private final String policyNumber;
    private final double surchargeRate;
    private final IInsurerGateway insurer;

    InsurancePayment(String policyNumber, double surchargeRate, IInsurerGateway insurer) {
        Guard.inv(Guard.hasText(policyNumber) && insurer != null,
                "InsurancePayment::PolicyWithOneInsurer");
        Guard.inv(surchargeRate >= 0 && surchargeRate <= 1, "InsurancePayment::ValidRate");
        this.policyNumber = policyNumber;
        this.surchargeRate = surchargeRate;
        this.insurer = insurer;
    }

    @Override
    public boolean authorise(CostEstimate e) { return insurer.validatePolicy(policyNumber); }

    /** BR6: the surcharge applies to operations and medicines. */
    @Override
    public double getSurcharge(List<ServiceItem> items) {
        return surchargeRate * items.stream()
                .filter(i -> i instanceof Operation || i instanceof Medicine)
                .mapToDouble(ServiceItem::getCost)
                .sum();
    }
}

class Insurer implements IInsurerGateway {
    private final String insurerName;
    private final Set<String> validPolicies = new HashSet<>();

    Insurer(String insurerName) { this.insurerName = insurerName; }

    String getInsurerName() { return insurerName; }
    void addPolicy(String policyNumber) { validPolicies.add(policyNumber); }

    @Override
    public boolean validatePolicy(String policyNumber) {
        return validPolicies.contains(policyNumber);
    }
}

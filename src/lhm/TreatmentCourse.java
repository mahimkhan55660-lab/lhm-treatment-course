package lhm;

import java.util.ArrayList;
import java.util.List;

enum CourseStatus { DRAFT, ACTIVE, CANCELLED }

/** The main domain class. It owns its service items and estimates (composition). */
class TreatmentCourse {
    private final String courseId;
    private final Client client;
    private final ContactPractitioner contactPractitioner;
    private final List<SurgeonConsultant> specialists = new ArrayList<>();
    private final List<ServiceItem> serviceItems = new ArrayList<>();
    private final List<CostEstimate> estimates = new ArrayList<>();
    private TreatmentBilling billing = new StandardBilling(new SelfFundedPayment());
    private PaymentMethod paymentMethod;          // 0..1, only set after authorisation
    private CourseStatus status = CourseStatus.DRAFT;
    private int expectedDurationDays;
    private boolean restart;
    private boolean allergyChecked;

    TreatmentCourse(String courseId, Client client, ContactPractitioner contactPractitioner) {
        this.courseId = courseId;
        this.client = client;
        this.contactPractitioner = contactPractitioner;
        checkInvariants();
    }

    /** True only if no item conflicts with any allergy of the client (BR2). */
    boolean isSafe(ServiceItem item) {
        return client.getMedicalHistory().getAllergies().stream()
                .noneMatch(item::conflictsWith);
    }

    /** The only way an item can enter a course. */
    boolean addServiceItem(ServiceItem item) {
        if (!isSafe(item)) return false;
        serviceItems.add(item);
        return true;
    }

    boolean removeServiceItem(ServiceItem item) { return serviceItems.remove(item); }

    double calculateBaseCost() {
        return serviceItems.stream().mapToDouble(ServiceItem::getCost).sum();
    }

    void addSpecialist(SurgeonConsultant s) { specialists.add(s); }
    void addEstimate(CostEstimate e) { estimates.add(e); }

    CostEstimate getLatestEstimate() {
        return estimates.isEmpty() ? null : estimates.get(estimates.size() - 1);
    }

    /** A change to the services makes the old estimate and payment out of date. */
    void invalidateEstimate() {
        if (getLatestEstimate() != null) getLatestEstimate().markOutdated();
        paymentMethod = null;
        billing.setPayment(new SelfFundedPayment());
    }

    /** OCL invariants of context TreatmentCourse. */
    void checkInvariants() {
        Guard.inv(client != null && contactPractitioner != null,
                "TreatmentCourse::OneClientOneContact");
        Guard.inv(specialists.stream().map(Practitioner::getStaffNo).distinct().count()
                == specialists.size(), "TreatmentCourse::UniqueSpecialists");
        if (status == CourseStatus.ACTIVE) {
            Guard.inv(!serviceItems.isEmpty(), "TreatmentCourse::ActiveHasItems");
            Guard.inv(serviceItems.stream().allMatch(this::isSafe),
                    "TreatmentCourse::NoAllergyConflict");
            Guard.inv(allergyChecked && expectedDurationDays > 0 && paymentMethod != null
                    && getLatestEstimate() != null && getLatestEstimate().isAccepted(),
                    "TreatmentCourse::ActiveIsAgreed");
        }
    }

    String getCourseId() { return courseId; }
    Client getClient() { return client; }
    ContactPractitioner getContactPractitioner() { return contactPractitioner; }
    List<SurgeonConsultant> getSpecialists() { return List.copyOf(specialists); }
    List<ServiceItem> getServiceItems() { return List.copyOf(serviceItems); }
    List<CostEstimate> getEstimates() { return List.copyOf(estimates); }
    TreatmentBilling getBilling() { return billing; }
    void setBilling(TreatmentBilling billing) { this.billing = billing; }
    PaymentMethod getPaymentMethod() { return paymentMethod; }
    void setPaymentMethod(PaymentMethod pm) { this.paymentMethod = pm; }
    CourseStatus getStatus() { return status; }
    void setStatus(CourseStatus s) { this.status = s; }
    int getExpectedDurationDays() { return expectedDurationDays; }
    void setExpectedDurationDays(int days) { this.expectedDurationDays = days; }
    boolean isRestart() { return restart; }
    /** Allergies may have changed, so a restarted course must be checked again. */
    void markAsRestart() {
        this.restart = true;
        this.allergyChecked = false;
    }
    boolean isAllergyChecked() { return allergyChecked; }
    void recordAllergyCheck() { this.allergyChecked = true; }
}

/** An external hospital that provides a specialist service. */
class ExternalMedicalCentre implements IExternalCentreGateway {
    private final String centreName;
    private final double handlingFee;

    ExternalMedicalCentre(String centreName, double handlingFee) {
        this.centreName = centreName;
        this.handlingFee = handlingFee;
    }

    String getCentreName() { return centreName; }

    @Override
    public double quoteCharge(ServiceItem item) { return item.getCost() + handlingFee; }
}

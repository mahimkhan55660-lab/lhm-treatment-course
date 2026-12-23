package lhm;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Facade for UC-01. It is the single entry point and controls the order of the steps.
 * It checks the OCL pre and postconditions of its operations.
 */
public class LHMSystem implements ITreatmentCourseManagement, IClientRecords,
        IBillingService, INotificationService {

    private final IDocumentStore documentStore;
    private final Map<String, Client> clients = new LinkedHashMap<>();
    private final List<TreatmentCourse> courses = new ArrayList<>();
    private final List<Notification> notifications = new ArrayList<>();
    private final List<String> log = new ArrayList<>();
    private int nextClient = 1;
    private int nextCourse = 1;

    LHMSystem(IDocumentStore documentStore) { this.documentStore = documentStore; }

    // ---------- IClientRecords ----------
    @Override
    public Client registerClient(String name, LocalDate dob, String contact) {
        Client c = new Client(String.format("C%03d", nextClient), name, dob, contact);
        nextClient++;
        clients.put(c.getClientId(), c);
        documentStore.storeDocument(c.getClientId(), "Registration form");
        return c;
    }

    /** Returns null for an unknown client, which starts flow 2a. */
    @Override
    public Client findClient(String clientId) { return clients.get(clientId); }

    @Override
    public List<Allergy> checkMedicalHistory(Client c) {
        requireRegistered(c);
        documentStore.retrieveDocuments(c.getClientId())
                .forEach(c.getMedicalHistory()::addEntry);
        courses.stream()
                .filter(tc -> tc.getClient() == c && tc.getStatus() == CourseStatus.DRAFT)
                .forEach(TreatmentCourse::recordAllergyCheck);
        return c.getAllergies();
    }

    // ---------- ITreatmentCourseManagement ----------
    @Override
    public TreatmentCourse startTreatmentCourse(Client c, ContactPractitioner cp) {
        requireRegistered(c);
        Guard.pre(cp != null && cp.isAvailable(), "startTreatmentCourse::AvailableContact");
        int sizeBefore = courses.size();
        TreatmentCourse tc = new TreatmentCourse(String.format("TC%03d", nextCourse++), c, cp);
        courses.add(tc);
        Guard.post(courses.size() == sizeBefore + 1 && tc.getStatus() == CourseStatus.DRAFT
                && tc.getClient() == c && tc.getContactPractitioner() == cp,
                "startTreatmentCourse::DraftCreated");
        return tc;
    }

    @Override
    public boolean addServiceItem(TreatmentCourse tc, ServiceItem item) {
        requireStatus(tc, CourseStatus.DRAFT, "addServiceItem::CourseIsDraft");
        Guard.pre(item != null && !tc.getServiceItems().contains(item),
                "addServiceItem::NewItem");
        Guard.pre(tc.isAllergyChecked(), "addServiceItem::HistoryChecked");
        int sizeBefore = tc.getServiceItems().size();
        boolean added = tc.addServiceItem(item);
        if (added) {
            tc.invalidateEstimate();
        } else {
            log.add(tc.getCourseId() + ": allergy conflict, rejected " + item.getDescription());
        }
        Guard.post(added == tc.isSafe(item)
                && tc.getServiceItems().size() == sizeBefore + (added ? 1 : 0),
                "addServiceItem::AddedOnlyIfSafe");
        tc.checkInvariants();
        return added;
    }

    @Override
    public void removeServiceItem(TreatmentCourse tc, ServiceItem item) {
        requireStatus(tc, CourseStatus.DRAFT, "removeServiceItem::CourseIsDraft");
        Guard.pre(tc.getServiceItems().contains(item), "removeServiceItem::ItemOnCourse");
        tc.removeServiceItem(item);
        tc.invalidateEstimate();
    }

    @Override
    public void assignSpecialist(TreatmentCourse tc, SurgeonConsultant s) {
        requireNotCancelled(tc, "assignSpecialist::CourseOpen");
        Guard.pre(s != null && s.isAvailable()
                && !tc.getSpecialists().contains(s), "assignSpecialist::AvailableAndNew");
        tc.addSpecialist(s);
        tc.checkInvariants();
    }

    @Override
    public void setDuration(TreatmentCourse tc, int days) {
        requireNotCancelled(tc, "setDuration::CourseOpen");
        Guard.pre(days > 0, "setDuration::PositiveDays");
        tc.setExpectedDurationDays(days);
        Guard.post(tc.getExpectedDurationDays() == days, "setDuration::Updated");
    }

    @Override
    public void restartTreatment(TreatmentCourse tc) {
        requireStatus(tc, CourseStatus.CANCELLED, "restartTreatment::WasCancelled");
        tc.invalidateEstimate();
        tc.markAsRestart();
        tc.setBilling(new RestartBilling(new SelfFundedPayment()));
        tc.setStatus(CourseStatus.DRAFT);
        Guard.post(tc.isRestart() && !tc.isAllergyChecked() && tc.getStatus() == CourseStatus.DRAFT,
                "restartTreatment::BackToDraft");
    }

    @Override
    public boolean referToExternalCentre(TreatmentCourse tc, ServiceItem item,
                                         ExternalMedicalCentre ec) {
        requireStatus(tc, CourseStatus.DRAFT, "referToExternalCentre::CourseIsDraft");
        Guard.pre(item != null && ec != null && !tc.getServiceItems().contains(item),
                "referToExternalCentre::ValidReferral");
        Guard.pre(tc.isAllergyChecked(), "referToExternalCentre::HistoryChecked");
        if (!tc.isSafe(item)) {
            log.add(tc.getCourseId() + ": allergy conflict, referral rejected "
                    + item.getDescription());
            return false;
        }
        ExternalReferralBilling billing;
        if (tc.getBilling() instanceof ExternalReferralBilling existing) {
            billing = existing;
        } else {
            billing = new ExternalReferralBilling(new SelfFundedPayment());
        }
        int sizeBefore = billing.getReferrals().size();
        billing.addReferral(item, ec);
        tc.setBilling(billing);
        tc.invalidateEstimate();
        Guard.post(billing.getReferrals().size() == sizeBefore + 1,
                "referToExternalCentre::ChargeRecorded");
        return true;
    }

    @Override
    public void confirmCourse(TreatmentCourse tc) {
        requireStatus(tc, CourseStatus.DRAFT, "confirmCourse::CourseIsDraft");
        CostEstimate e = tc.getLatestEstimate();
        Guard.pre(!tc.getServiceItems().isEmpty(), "confirmCourse::HasItems");
        Guard.pre(tc.getServiceItems().stream().allMatch(tc::isSafe),
                "confirmCourse::AllItemsSafe");
        Guard.pre(tc.isAllergyChecked(), "confirmCourse::HistoryChecked");
        Guard.pre(tc.getExpectedDurationDays() > 0, "confirmCourse::DurationSet");
        Guard.pre(e != null && e.isAccepted(), "confirmCourse::EstimateAccepted");
        Guard.pre(tc.getPaymentMethod() != null, "confirmCourse::PaymentAuthorised");
        tc.setStatus(CourseStatus.ACTIVE);
        tc.checkInvariants();
        sendNotification(tc, "Treatment course " + tc.getCourseId() + " is now ACTIVE");
        Guard.post(tc.getStatus() == CourseStatus.ACTIVE, "confirmCourse::IsActive");
    }

    @Override
    public void cancelCourse(TreatmentCourse tc, String reason) {
        requireNotCancelled(tc, "cancelCourse::CourseOpen");
        Guard.pre(Guard.hasText(reason), "cancelCourse::ReasonGiven");
        tc.setStatus(CourseStatus.CANCELLED);
        log.add(tc.getCourseId() + ": cancelled, " + reason);
        sendNotification(tc, "Treatment course " + tc.getCourseId() + " was cancelled");
        Guard.post(tc.getStatus() == CourseStatus.CANCELLED, "cancelCourse::IsCancelled");
    }

    // ---------- IBillingService ----------
    @Override
    public CostEstimate estimateCost(TreatmentCourse tc) {
        requireStatus(tc, CourseStatus.DRAFT, "estimateCost::CourseIsDraft");
        Guard.pre(!tc.getServiceItems().isEmpty(), "estimateCost::HasItems");
        int sizeBefore = tc.getEstimates().size();
        tc.invalidateEstimate();
        CostEstimate e = tc.getBilling().estimateCost(tc);
        tc.addEstimate(e);
        Guard.post(tc.getEstimates().size() == sizeBefore + 1 && !e.isAccepted()
                && e.getBaseAmount() == tc.calculateBaseCost()
                && e.getTotalAmount()
                   == e.getBaseAmount() + e.getAdjustment() + e.getSurcharge(),
                "estimateCost::NewUnacceptedEstimate");
        return e;
    }

    @Override
    public void recordClientDecision(CostEstimate e, boolean accepted) {
        TreatmentCourse tc = courses.stream()
                .filter(c -> e != null && c.getLatestEstimate() == e)
                .findFirst().orElse(null);
        Guard.pre(tc != null && tc.getStatus() == CourseStatus.DRAFT && !e.isOutdated(),
                "recordClientDecision::CurrentEstimate");
        if (accepted) {
            e.accept();
        } else {
            e.reject();
            tc.setPaymentMethod(null);
            log.add(tc.getCourseId() + ": estimate rejected by client");
        }
        Guard.post(e.isAccepted() == accepted, "recordClientDecision::Recorded");
    }

    @Override
    public boolean selectPayment(TreatmentCourse tc, PaymentMethod pm) {
        requireStatus(tc, CourseStatus.DRAFT, "selectPayment::CourseIsDraft");
        CostEstimate e = tc.getLatestEstimate();
        Guard.pre(pm != null && e != null && e.isAccepted(), "selectPayment::EstimateAccepted");
        TreatmentBilling billing = tc.getBilling();
        PaymentMethod previous = billing.getPayment();
        billing.setPayment(pm);                       // payer is swapped at run time
        if (!billing.settle(e)) {                     // flow 10b
            billing.setPayment(previous);
            log.add(tc.getCourseId() + ": insurance declined");
            return false;
        }
        e.applySurcharge(pm.getSurcharge(tc.getServiceItems()));   // flow 10a
        tc.setPaymentMethod(pm);
        Guard.post(tc.getPaymentMethod() == pm
                && e.getSurcharge() == pm.getSurcharge(tc.getServiceItems()),
                "selectPayment::PayerSet");
        return true;
    }

    // ---------- INotificationService ----------
    @Override
    public void sendNotification(TreatmentCourse tc, String msg) {
        Guard.pre(courses.contains(tc) && Guard.hasText(msg), "sendNotification::ValidRequest");
        int sizeBefore = notifications.size();
        List<String> recipients = new ArrayList<>();
        recipients.add(tc.getClient().getName());
        recipients.add(tc.getContactPractitioner().getName());
        tc.getSpecialists().forEach(s -> recipients.add(s.getName()));
        for (String r : recipients) {
            Notification n = new Notification(r, msg);
            n.send();
            notifications.add(n);
        }
        Guard.post(notifications.size() == sizeBefore + 2 + tc.getSpecialists().size(),
                "sendNotification::AllInformed");
    }

    List<TreatmentCourse> getCourses() { return List.copyOf(courses); }
    List<Notification> getNotifications() { return List.copyOf(notifications); }
    List<String> getLog() { return List.copyOf(log); }

    // ---------- shared guards ----------
    private void requireRegistered(Client c) {
        Guard.pre(c != null && clients.get(c.getClientId()) == c, "LHMSystem::RegisteredClient");
    }

    private void requireStatus(TreatmentCourse tc, CourseStatus expected, String name) {
        Guard.pre(tc != null && courses.contains(tc) && tc.getStatus() == expected, name);
    }

    private void requireNotCancelled(TreatmentCourse tc, String name) {
        Guard.pre(tc != null && courses.contains(tc)
                && tc.getStatus() != CourseStatus.CANCELLED, name);
    }
}

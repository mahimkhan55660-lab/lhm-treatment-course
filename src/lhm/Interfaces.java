package lhm;

import java.time.LocalDate;
import java.util.List;

// ---------- Provided interfaces (Assignment 1, Task 5) ----------
interface ITreatmentCourseManagement {
    TreatmentCourse startTreatmentCourse(Client c, ContactPractitioner cp);
    boolean addServiceItem(TreatmentCourse tc, ServiceItem item);
    void removeServiceItem(TreatmentCourse tc, ServiceItem item);
    void assignSpecialist(TreatmentCourse tc, SurgeonConsultant s);
    void setDuration(TreatmentCourse tc, int days);
    void restartTreatment(TreatmentCourse tc);
    boolean referToExternalCentre(TreatmentCourse tc, ServiceItem item, ExternalMedicalCentre ec);
    void confirmCourse(TreatmentCourse tc);
    void cancelCourse(TreatmentCourse tc, String reason);
}

interface IClientRecords {
    Client registerClient(String name, LocalDate dob, String contact);
    Client findClient(String clientId);
    List<Allergy> checkMedicalHistory(Client c);
}

interface IBillingService {
    CostEstimate estimateCost(TreatmentCourse tc);
    void recordClientDecision(CostEstimate e, boolean accepted);
    boolean selectPayment(TreatmentCourse tc, PaymentMethod pm);
}

interface INotificationService {
    void sendNotification(TreatmentCourse tc, String msg);
}

// ---------- Required interfaces (external systems) ----------
interface IInsurerGateway {
    boolean validatePolicy(String policyNumber);
}

interface IExternalCentreGateway {
    double quoteCharge(ServiceItem item);
}

interface IDocumentStore {
    List<String> retrieveDocuments(String clientId);
    void storeDocument(String clientId, String document);
}

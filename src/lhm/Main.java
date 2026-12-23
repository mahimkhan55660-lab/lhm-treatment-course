package lhm;

import java.time.LocalDate;
import java.util.List;

/** Command line demo of UC-01 using seed data. */
public class Main {
    public static void main(String[] args) {
        LHMSystem lhm = new LHMSystem(new InMemoryDocumentStore());
        ContactPractitioner patel = new ContactPractitioner("P001", "Dr Patel");
        SurgeonConsultant okafor = new SurgeonConsultant("S001", "Ms Okafor", "FRCS");
        Insurer insurer = new Insurer("SafeHealth");
        insurer.addPolicy("POL-1001");

        System.out.println("== Main success scenario ==");
        Client sara = lhm.findClient("C001");
        if (sara == null) {                                           // flow 2a
            sara = lhm.registerClient("Sara Khan", LocalDate.of(1990, 4, 12), "sara@example.com");
            System.out.println("Registered new client " + sara.getClientId());
        }
        sara.getMedicalHistory().addAllergy(new Allergy("Penicillin", "Severe"));

        TreatmentCourse tc = lhm.startTreatmentCourse(sara, patel);
        System.out.println(tc.getCourseId() + " created, status " + tc.getStatus());
        System.out.println("Allergies: " + lhm.checkMedicalHistory(sara));

        add(lhm, tc, new Consultation("Initial consultation", 100));
        add(lhm, tc, new Medicine("Amoxicillin", 8, 2, List.of("Penicillin")));   // flow 4a
        add(lhm, tc, new Medicine("Clarithromycin", 12, 2, List.of("Clarithromycin")));
        add(lhm, tc, new Operation("Knee arthroscopy", 1500, List.of("Propofol")));

        lhm.assignSpecialist(tc, okafor);                             // flow 6a
        lhm.setDuration(tc, 30);

        CostEstimate e = lhm.estimateCost(tc);
        System.out.println(patel.presentEstimate(e));
        lhm.recordClientDecision(e, true);

        lhm.selectPayment(tc, new InsurancePayment("POL-1001", 0.10, insurer));   // flow 10a
        System.out.println("With insurance: " + e.summary() + ", accepted=" + e.isAccepted());
        lhm.recordClientDecision(e, true);                            // client confirms again
        lhm.confirmCourse(tc);
        System.out.println(tc.getCourseId() + " status " + tc.getStatus()
                + ", notifications sent: " + lhm.getNotifications().size());

        System.out.println("== Restart, referral and declined insurance ==");
        lhm.cancelCourse(tc, "Client postponed treatment");
        lhm.restartTreatment(tc);                                     // flow 2b
        lhm.checkMedicalHistory(sara);                                // check again
        ExternalMedicalCentre centre = new ExternalMedicalCentre("City Heart Centre", 50);
        lhm.referToExternalCentre(tc, new Consultation("Cardiac review", 200), centre);  // 6b
        CostEstimate e2 = lhm.estimateCost(tc);
        lhm.recordClientDecision(e2, false);                          // flow 9a
        System.out.println("Estimate rejected, practitioner revises the services");
        lhm.removeServiceItem(tc, tc.getServiceItems().get(0));
        CostEstimate e3 = lhm.estimateCost(tc);
        System.out.println(patel.presentEstimate(e3));
        lhm.recordClientDecision(e3, true);

        boolean ok = lhm.selectPayment(tc, new InsurancePayment("POL-9999", 0.10, insurer));
        System.out.println("Insurance authorised: " + ok);            // flow 10b
        lhm.selectPayment(tc, new SelfFundedPayment());
        lhm.confirmCourse(tc);
        System.out.println(tc.getCourseId() + " status " + tc.getStatus() + " (self-funded)");

        System.out.println("== OCL guard demo ==");
        try {
            lhm.setDuration(tc, 0);
        } catch (ConstraintViolationException ex) {
            System.out.println("Blocked: " + ex.getMessage());
        }

        System.out.println("== Log ==");
        lhm.getLog().forEach(System.out::println);
    }

    private static void add(LHMSystem lhm, TreatmentCourse tc, ServiceItem item) {
        boolean added = lhm.addServiceItem(tc, item);
        System.out.println((added ? "Added: " : "REJECTED (allergy): ") + item.getDescription());
    }
}

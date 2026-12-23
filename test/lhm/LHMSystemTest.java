package lhm;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

class LHMSystemTest {
    private static final double DELTA = 0.001;

    private LHMSystem lhm;
    private ContactPractitioner patel;
    private SurgeonConsultant okafor;
    private Insurer insurer;
    private Client sara;
    private TreatmentCourse tc;

    @BeforeEach
    void seedData() {
        lhm = new LHMSystem(new InMemoryDocumentStore());
        patel = new ContactPractitioner("P001", "Dr Patel");
        okafor = new SurgeonConsultant("S001", "Ms Okafor", "FRCS");
        insurer = new Insurer("SafeHealth");
        insurer.addPolicy("POL-1001");
        sara = lhm.registerClient("Sara Khan", LocalDate.of(1990, 4, 12), "sara@example.com");
        sara.getMedicalHistory().addAllergy(new Allergy("Penicillin", "Severe"));
        tc = lhm.startTreatmentCourse(sara, patel);
        lhm.checkMedicalHistory(sara);
    }

    // ---------- helpers ----------
    private static ServiceItem consultation() {
        return new Consultation("Consultation", 100);
    }

    private static ServiceItem tablets() {          // cost 12 x 2 = 24
        return new Medicine("Clarithromycin", 12, 2, List.of("Clarithromycin"));
    }

    private CostEstimate acceptedEstimate() {
        lhm.addServiceItem(tc, consultation());
        lhm.addServiceItem(tc, tablets());
        lhm.setDuration(tc, 14);
        CostEstimate e = lhm.estimateCost(tc);
        lhm.recordClientDecision(e, true);
        return e;
    }

    private static void assertBroken(String constraint, Executable action) {
        ConstraintViolationException ex =
                assertThrows(ConstraintViolationException.class, action);
        assertTrue(ex.getMessage().startsWith(constraint), ex.getMessage());
    }

    // ---------- main flow ----------
    @Test
    @DisplayName("Main flow: self-funded course becomes ACTIVE")
    void mainFlowActivatesCourse() {
        CostEstimate e = acceptedEstimate();
        assertEquals(124.0, e.getTotalAmount(), DELTA);
        assertTrue(lhm.selectPayment(tc, new SelfFundedPayment()));
        lhm.confirmCourse(tc);
        assertEquals(CourseStatus.ACTIVE, tc.getStatus());
        assertEquals(2, lhm.getNotifications().size());
        assertTrue(lhm.getNotifications().stream().allMatch(Notification::isSent));
    }

    // ---------- alternative flows ----------
    @Test
    @DisplayName("2a: unknown client is registered")
    void flow2aRegisterNewClient() {
        assertNull(lhm.findClient("C999"));
        Client tom = lhm.registerClient("Tom Lee", LocalDate.of(2001, 1, 5), "tom@example.com");
        assertSame(tom, lhm.findClient(tom.getClientId()));
        assertTrue(tom.getAllergies().isEmpty());
        lhm.checkMedicalHistory(tom);
        assertTrue(tom.getMedicalHistory().getEntries().contains("Registration form"));
    }

    @Test
    @DisplayName("2b: restart adds the restart fee and needs a new allergy check")
    void flow2bRestartAddsFee() {
        lhm.addServiceItem(tc, consultation());
        lhm.cancelCourse(tc, "Paused");
        lhm.restartTreatment(tc);
        assertTrue(tc.isRestart());
        assertFalse(tc.isAllergyChecked());
        CostEstimate e = lhm.estimateCost(tc);
        assertEquals(175.0, e.getTotalAmount(), DELTA);
    }

    @Test
    @DisplayName("4a: item that conflicts with an allergy is rejected and logged")
    void flow4aAllergyConflict() {
        ServiceItem unsafe = new Medicine("Amoxicillin", 8, 1, List.of("penicillin"));
        assertFalse(lhm.addServiceItem(tc, unsafe));
        assertTrue(tc.getServiceItems().isEmpty());
        assertTrue(lhm.getLog().get(0).contains("allergy conflict"));
    }

    @Test
    @DisplayName("4a: each item type with substances checks for conflicts")
    void flow4aPolymorphicConflictCheck() {
        Allergy a = new Allergy("Latex", "Mild");
        List<String> latex = List.of("Latex");
        assertTrue(new Operation("Op", 10, latex).conflictsWith(a));
        assertTrue(new Vaccination("Vac", 10, latex).conflictsWith(a));
        assertTrue(new Prescription("Rx", 10, latex).conflictsWith(a));
        assertFalse(new ClinicalReport("Report", 10).conflictsWith(a));
    }

    @Test
    @DisplayName("6a: specialist is assigned and also notified")
    void flow6aAssignSpecialist() {
        lhm.assignSpecialist(tc, okafor);
        lhm.sendNotification(tc, "Team updated");
        assertEquals(List.of(okafor), tc.getSpecialists());
        assertEquals(3, lhm.getNotifications().size());
    }

    @Test
    @DisplayName("6b: external centre charge is added to the estimate")
    void flow6bExternalReferral() {
        lhm.addServiceItem(tc, consultation());
        ExternalMedicalCentre centre = new ExternalMedicalCentre("City Heart", 50);
        assertTrue(lhm.referToExternalCentre(tc, new Consultation("Cardiac", 200), centre));
        CostEstimate e = lhm.estimateCost(tc);
        assertInstanceOf(ExternalReferralBilling.class, tc.getBilling());
        assertEquals(250.0, e.getAdjustment(), DELTA);
        assertEquals(350.0, e.getTotalAmount(), DELTA);
    }

    @Test
    @DisplayName("6b + 2b: a restarted and referred course pays both charges")
    void restartAndReferralBothCharged() {
        lhm.addServiceItem(tc, consultation());
        lhm.cancelCourse(tc, "Paused");
        lhm.restartTreatment(tc);
        lhm.checkMedicalHistory(sara);
        lhm.referToExternalCentre(tc, new Consultation("Cardiac", 200),
                new ExternalMedicalCentre("City Heart", 50));
        assertEquals(325.0, lhm.estimateCost(tc).getAdjustment(), DELTA);
    }

    @Test
    @DisplayName("9a: rejected estimate is revised and a new one accepted")
    void flow9aRejectThenRevise() {
        ServiceItem extra = new ClinicalReport("Extra report", 60);
        lhm.addServiceItem(tc, consultation());
        lhm.addServiceItem(tc, extra);
        CostEstimate first = lhm.estimateCost(tc);
        lhm.recordClientDecision(first, false);
        assertFalse(first.isAccepted());
        lhm.removeServiceItem(tc, extra);
        CostEstimate second = lhm.estimateCost(tc);
        lhm.recordClientDecision(second, true);
        assertEquals(2, tc.getEstimates().size());
        assertEquals(100.0, second.getTotalAmount(), DELTA);
    }

    @Test
    @DisplayName("9a: client withdraws and the course is cancelled")
    void flow9aClientWithdraws() {
        lhm.addServiceItem(tc, consultation());
        lhm.recordClientDecision(lhm.estimateCost(tc), false);
        lhm.cancelCourse(tc, "Client withdrew");
        assertEquals(CourseStatus.CANCELLED, tc.getStatus());
    }

    @Test
    @DisplayName("10a: surcharge changes the total and the client confirms again")
    void flow10aInsuranceSurcharge() {
        CostEstimate e = acceptedEstimate();
        assertTrue(lhm.selectPayment(tc, new InsurancePayment("POL-1001", 0.10, insurer)));
        assertEquals(2.4, e.getSurcharge(), DELTA);      // 10% of the medicine only
        assertEquals(126.4, e.getTotalAmount(), DELTA);
        assertFalse(e.isAccepted());
        assertBroken("confirmCourse::EstimateAccepted", () -> lhm.confirmCourse(tc));
        lhm.recordClientDecision(e, true);
        lhm.confirmCourse(tc);
        assertEquals(CourseStatus.ACTIVE, tc.getStatus());
    }

    @Test
    @DisplayName("10b: declined policy, client switches to self-pay")
    void flow10bDeclinedThenSelfPay() {
        CostEstimate e = acceptedEstimate();
        assertFalse(lhm.selectPayment(tc, new InsurancePayment("POL-9999", 0.10, insurer)));
        assertNull(tc.getPaymentMethod());
        assertEquals(124.0, e.getTotalAmount(), DELTA);
        assertTrue(lhm.selectPayment(tc, new SelfFundedPayment()));
        lhm.confirmCourse(tc);
        assertEquals(CourseStatus.ACTIVE, tc.getStatus());
    }

    // ---------- OCL constraints and boundary values ----------
    @Test
    @DisplayName("OCL: contact practitioner must be available")
    void unavailableContactBlocked() {
        patel.setAvailable(false);
        assertBroken("startTreatmentCourse::AvailableContact",
                () -> lhm.startTreatmentCourse(sara, patel));
    }

    @Test
    @DisplayName("OCL: client must be registered with the system")
    void unregisteredClientBlocked() {
        Client stranger = new Client("C001", "Other", LocalDate.of(1980, 1, 1), "x@example.com");
        assertBroken("LHMSystem::RegisteredClient",
                () -> lhm.startTreatmentCourse(stranger, patel));
    }

    @Test
    @DisplayName("OCL: history must be checked before an item is added")
    void historyMustBeCheckedFirst() {
        TreatmentCourse other = lhm.startTreatmentCourse(sara, patel);
        assertBroken("addServiceItem::HistoryChecked",
                () -> lhm.addServiceItem(other, consultation()));
    }

    @Test
    @DisplayName("Boundary: duration -1 and 0 invalid, 1 valid and changeable")
    void durationBoundary() {
        assertBroken("setDuration::PositiveDays", () -> lhm.setDuration(tc, -1));
        assertBroken("setDuration::PositiveDays", () -> lhm.setDuration(tc, 0));
        lhm.setDuration(tc, 1);
        lhm.setDuration(tc, 365);
        assertEquals(365, tc.getExpectedDurationDays());
    }

    @Test
    @DisplayName("Boundary: cost 0 valid, -0.01 invalid, quantity 0 invalid")
    void itemBoundaries() {
        assertDoesNotThrow(() -> new Consultation("Free check-up", 0));
        assertBroken("ServiceItem::NonNegativeCost", () -> new Consultation("Bad", -0.01));
        assertBroken("Medicine::PositiveQuantity",
                () -> new Medicine("Bad", 5, 0, List.of()));
    }

    @Test
    @DisplayName("Boundary: surcharge rate must be between 0 and 1")
    void surchargeRateBoundary() {
        assertDoesNotThrow(() -> new InsurancePayment("P", 0.0, insurer));
        assertDoesNotThrow(() -> new InsurancePayment("P", 1.0, insurer));
        assertBroken("InsurancePayment::ValidRate",
                () -> new InsurancePayment("P", -0.01, insurer));
        assertBroken("InsurancePayment::ValidRate",
                () -> new InsurancePayment("P", 1.01, insurer));
    }

    @Test
    @DisplayName("OCL: empty course cannot be estimated or confirmed")
    void emptyCourseBlocked() {
        assertBroken("estimateCost::HasItems", () -> lhm.estimateCost(tc));
        assertBroken("confirmCourse::HasItems", () -> lhm.confirmCourse(tc));
    }

    @Test
    @DisplayName("OCL: cannot confirm without authorised payment")
    void confirmNeedsPayment() {
        acceptedEstimate();
        assertBroken("confirmCourse::PaymentAuthorised", () -> lhm.confirmCourse(tc));
        assertEquals(CourseStatus.DRAFT, tc.getStatus());
    }

    @Test
    @DisplayName("OCL: a change to the items makes the old estimate invalid")
    void oldEstimateCannotBeAccepted() {
        CostEstimate old = acceptedEstimate();
        lhm.addServiceItem(tc, new ClinicalReport("Report", 40));
        assertFalse(old.isAccepted());
        assertBroken("recordClientDecision::CurrentEstimate",
                () -> lhm.recordClientDecision(old, true));
    }

    @Test
    @DisplayName("OCL: allergy found later stops confirmation")
    void lateAllergyStopsConfirm() {
        acceptedEstimate();
        lhm.selectPayment(tc, new SelfFundedPayment());
        sara.getMedicalHistory().addAllergy(new Allergy("Clarithromycin", "Severe"));
        assertBroken("confirmCourse::AllItemsSafe", () -> lhm.confirmCourse(tc));
    }

    @Test
    @DisplayName("OCL invariant: same specialist cannot be added twice")
    void duplicateSpecialistBlocked() {
        lhm.assignSpecialist(tc, okafor);
        assertBroken("assignSpecialist::AvailableAndNew",
                () -> lhm.assignSpecialist(tc, okafor));
    }

    @Test
    @DisplayName("OCL invariant: ACTIVE course without items is detected")
    void activeInvariantDetected() {
        tc.setStatus(CourseStatus.ACTIVE);       // bypasses the facade on purpose
        assertBroken("TreatmentCourse::ActiveHasItems", tc::checkInvariants);
    }
}

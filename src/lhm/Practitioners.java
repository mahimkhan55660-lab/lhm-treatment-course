package lhm;

/** Common data for all staff (abstraction). */
abstract class Practitioner {
    private final String staffNo;
    private final String name;
    private boolean available = true;

    Practitioner(String staffNo, String name) {
        this.staffNo = staffNo;
        this.name = name;
    }

    String getStaffNo() { return staffNo; }
    String getName() { return name; }
    boolean isAvailable() { return available; }
    void setAvailable(boolean available) { this.available = available; }
    abstract String getRole();
}

/** Leads the course and presents the estimate (BR1, BR3). */
class ContactPractitioner extends Practitioner {
    ContactPractitioner(String staffNo, String name) { super(staffNo, name); }

    String presentEstimate(CostEstimate e) {
        return getName() + " presents estimate: " + e.summary();
    }

    @Override
    String getRole() { return "Contact Practitioner"; }
}

/** Specialist used for complex treatments (BR9). */
class SurgeonConsultant extends Practitioner {
    private final String qualification;

    SurgeonConsultant(String staffNo, String name, String qualification) {
        super(staffNo, name);
        this.qualification = qualification;
    }

    String getQualification() { return qualification; }

    @Override
    String getRole() { return "Surgeon/Consultant (" + qualification + ")"; }
}

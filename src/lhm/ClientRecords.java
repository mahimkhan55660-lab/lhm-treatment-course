package lhm;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A known allergy (BR2). It never changes after it is created. */
record Allergy(String substance, String severity) {
    Allergy {
        Guard.inv(Guard.hasText(substance) && Guard.hasText(severity), "Allergy::DetailsGiven");
    }
}

/** Composed by Client: it is created by the client and cannot be replaced. */
class MedicalHistory {
    private final List<String> entries = new ArrayList<>();
    private final List<Allergy> allergies = new ArrayList<>();

    void addEntry(String e) { if (!entries.contains(e)) entries.add(e); }
    void addAllergy(Allergy a) { allergies.add(a); }
    List<String> getEntries() { return List.copyOf(entries); }
    List<Allergy> getAllergies() { return List.copyOf(allergies); }
}

class Client {
    private final String clientId;
    private final String name;
    private final LocalDate dateOfBirth;
    private final String contact;
    private final MedicalHistory medicalHistory = new MedicalHistory();   // composition 1 to 1

    Client(String clientId, String name, LocalDate dateOfBirth, String contact) {
        Guard.inv(Guard.hasText(name) && Guard.hasText(contact)
                && dateOfBirth != null && !dateOfBirth.isAfter(LocalDate.now()),
                "Client::ValidDetails");
        this.clientId = clientId;
        this.name = name;
        this.dateOfBirth = dateOfBirth;
        this.contact = contact;
    }

    String getClientId() { return clientId; }
    String getName() { return name; }
    LocalDate getDateOfBirth() { return dateOfBirth; }
    String getContact() { return contact; }
    MedicalHistory getMedicalHistory() { return medicalHistory; }
    List<Allergy> getAllergies() { return medicalHistory.getAllergies(); }
}

/** Simple stand-in for the existing Enterprise Document Management System. */
class InMemoryDocumentStore implements IDocumentStore {
    private final Map<String, List<String>> documents = new HashMap<>();

    @Override
    public List<String> retrieveDocuments(String clientId) {
        return List.copyOf(documents.getOrDefault(clientId, List.of()));
    }

    @Override
    public void storeDocument(String clientId, String document) {
        documents.computeIfAbsent(clientId, k -> new ArrayList<>()).add(document);
    }
}

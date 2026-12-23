package lhm;

import java.util.List;

/** Common behaviour of all billable items. */
abstract class ServiceItem {
    private final String description;
    private final double baseCost;

    ServiceItem(String description, double baseCost) {
        Guard.inv(Guard.hasText(description), "ServiceItem::DescriptionGiven");
        Guard.inv(baseCost >= 0, "ServiceItem::NonNegativeCost");
        this.description = description;
        this.baseCost = baseCost;
    }

    String getDescription() { return description; }
    double getBaseCost() { return baseCost; }

    double getCost() { return baseCost; }

    /** By default an item has no substance that can cause an allergy. */
    boolean conflictsWith(Allergy a) { return false; }

    /** Case-insensitive match between a list of substances and one allergy. */
    protected static boolean containsSubstance(List<String> substances, Allergy a) {
        return substances.stream().anyMatch(s -> s.equalsIgnoreCase(a.substance()));
    }
}

class Operation extends ServiceItem {
    static final double THEATRE_FEE = 500.0;
    private final List<String> anaestheticAgents;

    Operation(String description, double baseCost, List<String> anaestheticAgents) {
        super(description, baseCost);
        this.anaestheticAgents = List.copyOf(anaestheticAgents);
    }

    @Override
    double getCost() { return getBaseCost() + THEATRE_FEE; }

    @Override
    boolean conflictsWith(Allergy a) { return containsSubstance(anaestheticAgents, a); }
}

class Vaccination extends ServiceItem {
    private final List<String> components;

    Vaccination(String description, double baseCost, List<String> components) {
        super(description, baseCost);
        this.components = List.copyOf(components);
    }

    @Override
    boolean conflictsWith(Allergy a) { return containsSubstance(components, a); }
}

class Consultation extends ServiceItem {
    Consultation(String description, double baseCost) { super(description, baseCost); }
}

class Medicine extends ServiceItem {
    private final List<String> ingredients;
    private final int quantity;

    /** baseCost is the price of one pack. */
    Medicine(String description, double baseCost, int quantity, List<String> ingredients) {
        super(description, baseCost);
        Guard.inv(quantity >= 1, "Medicine::PositiveQuantity");
        this.quantity = quantity;
        this.ingredients = List.copyOf(ingredients);
    }

    @Override
    double getCost() { return getBaseCost() * quantity; }

    @Override
    boolean conflictsWith(Allergy a) { return containsSubstance(ingredients, a); }
}

class ClinicalReport extends ServiceItem {
    ClinicalReport(String description, double baseCost) { super(description, baseCost); }
}

class Prescription extends ServiceItem {
    private final List<String> ingredients;

    Prescription(String description, double baseCost, List<String> ingredients) {
        super(description, baseCost);
        this.ingredients = List.copyOf(ingredients);
    }

    @Override
    boolean conflictsWith(Allergy a) { return containsSubstance(ingredients, a); }
}

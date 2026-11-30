package com.satisfactorycopilot.application.factory;

import com.satisfactorycopilot.application.planning.FieldError;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Règles de forme d'un relevé d'usine (D-114, D-121), comme {@code PlanQueryValidator} pour une demande de plan :
 * erreurs par champ, avec le chemin du champ ({@code machines[3].clock}). Les ids ne sont <strong>pas</strong>
 * vérifiés contre le catalogue : un id inconnu est ignoré et compté par le cas d'usage, jamais refusé (D-121).
 * <p>
 * Un relevé valide est rendu avec les productivités supérieures à 1 ramenées à 1 : le jeu mesure parfois 1,03, un
 * bruit de mesure et non une production au-dessus du nominal (D-116).
 */
final class FactorySnapshotValidator {

    /** Plus de machines que n'en porte une partie réelle ; borne le travail et la taille de la réponse. */
    static final int MAX_MACHINES = 50_000;

    /** Horloge maximale du jeu : 250 %. */
    static final double MAX_CLOCK = 2.5;

    /** Plus haute productivité acceptée : au-delà de 1,05, la mesure n'a plus de sens. */
    static final double MAX_PRODUCTIVITY = 1.05;

    /** Puissance maximale acceptée, en MW : bien au-delà de toute usine réelle, elle borne les sommes du tableau. */
    static final double MAX_POWER_MW = 1e6;

    /**
     * Nombre d'erreurs rapportées au plus : 50 000 machines fausses donneraient une réponse de plusieurs Mo. Une ligne
     * finale dit que les suivantes sont omises.
     */
    static final int MAX_ERRORS = 100;

    private FactorySnapshotValidator() {
    }

    /**
     * @return le relevé avec les productivités ramenées à 1 au plus
     * @throws InvalidFactorySnapshotException si une règle est enfreinte, avec toutes les erreurs de forme
     */
    static FactorySnapshot validate(FactorySnapshot snapshot) {
        Errors errors = new Errors();
        checkSchematics(snapshot.schematicIds(), errors);
        checkMachines(snapshot.machines(), errors);
        if (!errors.list.isEmpty()) {
            if (errors.truncated) {
                errors.list.add(new FieldError("machines", "d'autres erreurs sont omises (au plus " + MAX_ERRORS
                        + " rapportées)"));
            }
            throw new InvalidFactorySnapshotException(errors.list);
        }
        return new FactorySnapshot(snapshot.schematicIds(),
                snapshot.machines().stream().map(FactorySnapshotValidator::cappedProductivity).toList());
    }

    private static SnapshotMachine cappedProductivity(SnapshotMachine machine) {
        Double productivity = machine.productivity();
        return productivity != null && productivity > 1 ? machine.withProductivity(1.0) : machine;
    }

    private static void checkSchematics(List<String> ids, Errors errors) {
        if (ids == null) {
            errors.add("schematicIds", "est obligatoire");
            return;
        }
        for (int i = 0; i < ids.size(); i++) {
            if (ids.get(i) == null || ids.get(i).isBlank()) {
                errors.add("schematicIds[" + i + "]", "ne doit pas être vide");
            }
        }
    }

    private static void checkMachines(List<SnapshotMachine> machines, Errors errors) {
        if (machines == null) {
            errors.add("machines", "est obligatoire");
            return;
        }
        if (machines.size() > MAX_MACHINES) {
            errors.add("machines", "au plus " + MAX_MACHINES + " machines, reçu " + machines.size());
            return;
        }
        for (int i = 0; i < machines.size(); i++) {
            checkMachine(machines.get(i), "machines[" + i + "]", errors);
        }
    }

    private static void checkMachine(SnapshotMachine machine, String path, Errors errors) {
        if (machine == null) {
            errors.add(path, "ne doit pas être nul");
            return;
        }
        checkKind(machine.kind(), path + ".kind", errors);
        if (machine.machineId() == null || machine.machineId().isBlank()) {
            errors.add(path + ".machineId", "est obligatoire");
        }
        double clock = machine.clock();
        if (!Double.isFinite(clock)) {
            errors.add(path + ".clock", "doit être un nombre fini");
        } else if (clock <= 0 || clock > MAX_CLOCK) {
            errors.add(path + ".clock", "doit être dans ]0 ; 2,5], reçu " + clock);
        }
        Double productivity = machine.productivity();
        if (productivity != null) {
            if (!Double.isFinite(productivity)) {
                errors.add(path + ".productivity", "doit être un nombre fini");
            } else if (productivity < 0 || productivity > MAX_PRODUCTIVITY) {
                errors.add(path + ".productivity", "doit être dans [0 ; 1,05], reçu " + productivity);
            }
        }
        checkPosition(machine.position(), path + ".position", errors);
        checkStacks(machine.inputs(), path + ".inputs", errors);
        checkStacks(machine.outputs(), path + ".outputs", errors);
        checkPower(machine.capacityMW(), path + ".capacityMW", errors);
        checkPower(machine.instantMW(), path + ".instantMW", errors);
    }

    private static void checkPosition(Position position, String path, Errors errors) {
        if (position == null) {
            errors.add(path, "est obligatoire");
            return;
        }
        checkCoordinate(position.x(), path + ".x", errors);
        checkCoordinate(position.y(), path + ".y", errors);
        checkCoordinate(position.z(), path + ".z", errors);
    }

    private static void checkCoordinate(double value, String field, Errors errors) {
        if (!Double.isFinite(value)) {
            errors.add(field, "doit être un nombre fini");
        }
    }

    private static void checkKind(String kind, String field, Errors errors) {
        if (kind == null || kind.isBlank()) {
            errors.add(field, "est obligatoire");
        } else if (Arrays.stream(MachineKind.values()).noneMatch(k -> k.name().equals(kind))) {
            errors.add(field, "doit valoir PRODUCTION, EXTRACTION, GENERATION ou CONSUMER, reçu " + kind);
        }
    }

    private static void checkStacks(List<Stack> stacks, String path, Errors errors) {
        if (stacks == null) {
            errors.add(path, "est obligatoire");
            return;
        }
        for (int i = 0; i < stacks.size(); i++) {
            String stackPath = path + "[" + i + "]";
            Stack stack = stacks.get(i);
            if (stack == null) {
                errors.add(stackPath, "ne doit pas être nul");
                continue;
            }
            if (stack.itemId() == null || stack.itemId().isBlank()) {
                errors.add(stackPath + ".itemId", "est obligatoire");
            }
            if (!Double.isFinite(stack.count())) {
                errors.add(stackPath + ".count", "doit être un nombre fini");
            } else if (stack.count() < 0) {
                errors.add(stackPath + ".count", "doit être ≥ 0, reçu " + stack.count());
            }
        }
    }

    /** Puissance facultative : absente, ou finie, positive ou nulle et d'au plus {@link #MAX_POWER_MW}. */
    private static void checkPower(Double megawatts, String field, Errors errors) {
        if (megawatts == null) {
            return;
        }
        if (!Double.isFinite(megawatts)) {
            errors.add(field, "doit être un nombre fini");
        } else if (megawatts < 0) {
            errors.add(field, "doit être ≥ 0, reçu " + megawatts);
        } else if (megawatts > MAX_POWER_MW) {
            errors.add(field, "doit être ≤ " + (long) MAX_POWER_MW + " MW, reçu " + megawatts);
        }
    }

    /** Liste d'erreurs bornée à {@link #MAX_ERRORS}. */
    private static final class Errors {
        final List<FieldError> list = new ArrayList<>();
        boolean truncated;

        void add(String field, String message) {
            if (list.size() < MAX_ERRORS) {
                list.add(new FieldError(field, message));
            } else {
                truncated = true;
            }
        }
    }
}

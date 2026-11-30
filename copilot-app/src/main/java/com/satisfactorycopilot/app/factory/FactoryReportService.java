package com.satisfactorycopilot.app.factory;

import com.satisfactorycopilot.app.api.dto.FactoryReportDto;
import com.satisfactorycopilot.app.api.dto.FactorySnapshotDto;
import com.satisfactorycopilot.application.factory.FactoryReportUseCase;
import com.satisfactorycopilot.application.factory.InvalidFactorySnapshotException;
import com.satisfactorycopilot.application.planning.FieldError;

import java.util.Set;

/** Traduit le relevé HTTP, appelle le cas d'usage et traduit le tableau (D-114, D-115). */
public class FactoryReportService {

    private final FactoryReportUseCase useCase;

    public FactoryReportService(FactoryReportUseCase useCase) {
        this.useCase = useCase;
    }

    /**
     * Calcule le tableau de bord du relevé.
     *
     * @throws InvalidFactorySnapshotException si le relevé enfreint une règle de forme
     */
    public FactoryReportDto report(FactorySnapshotDto dto) {
        Set<String> absent = FactoryReportMapper.absentNumbers(dto);
        try {
            return FactoryReportMapper.toDto(useCase.report(FactoryReportMapper.toSnapshot(dto)));
        } catch (InvalidFactorySnapshotException e) {
            if (absent.isEmpty()) {
                throw e;
            }
            // Un nombre absent est passé en NaN au cas d'usage : on dit « est obligatoire » plutôt que « nombre fini ».
            throw new InvalidFactorySnapshotException(e.errors().stream()
                    .map(error -> absent.contains(error.field()) ? new FieldError(error.field(), "est obligatoire")
                            : error).toList());
        }
    }
}

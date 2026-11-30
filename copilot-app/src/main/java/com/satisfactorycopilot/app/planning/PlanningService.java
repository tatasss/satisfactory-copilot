package com.satisfactorycopilot.app.planning;

import com.satisfactorycopilot.app.api.dto.PlanRequestDto;
import com.satisfactorycopilot.app.api.dto.PlanResponse;
import com.satisfactorycopilot.application.catalog.CatalogSource;
import com.satisfactorycopilot.application.planning.InvalidPlanQueryException;
import com.satisfactorycopilot.application.planning.PlanQuery;
import com.satisfactorycopilot.application.planning.PlanningUseCase;
import com.satisfactorycopilot.domain.GameCatalog;
import com.satisfactorycopilot.solver.Infeasible;
import com.satisfactorycopilot.solver.Plan;
import com.satisfactorycopilot.solver.PlanMode;
import com.satisfactorycopilot.solver.PlanRequest;
import com.satisfactorycopilot.solver.PlanResult;
import com.satisfactorycopilot.solver.ProductionPlanner;
import com.satisfactorycopilot.solver.Unbounded;
import org.springframework.stereotype.Service;

import java.util.List;

/** Traduit une demande HTTP en {@link PlanQuery}, appelle le cas d'usage et traduit son résultat (D-26, D-64). */
@Service
public class PlanningService {

    private final CatalogSource catalogSource;
    private final PlanningUseCase useCase;

    public PlanningService(CatalogSource catalogSource, ProductionPlanner planner) {
        this.catalogSource = catalogSource;
        this.useCase = new PlanningUseCase(catalogSource, planner);
    }

    /**
     * Calcule le plan demandé.
     *
     * @throws InvalidPlanQueryException si la requête enfreint une règle de D-17
     * @throws InfeasiblePlanException   si les objectifs ne sont pas atteignables
     * @throws UnboundedPlanException    si, en mode maximiser, rien ne borne la production
     */
    public PlanResponse plan(PlanRequestDto dto) {
        GameCatalog catalog = catalogSource.catalog();
        PlanQuery query = toQuery(dto);
        PlanResult result = useCase.plan(query);
        // La requête est validée : le mode vaut FIXED, MAXIMISE ou null.
        PlanMode mode = query.mode() == null ? PlanMode.FIXED : PlanMode.valueOf(query.mode());
        return switch (result) {
            case Plan plan -> PlanMapper.toResponse(catalog, plan, mode.name());
            case Infeasible infeasible -> throw new InfeasiblePlanException(
                    PlanMapper.toInfeasible(catalog, infeasible, mode.name(), useCase.explain(query, infeasible).text()),
                    infeasible.message());
            case Unbounded unbounded when mode == PlanMode.MAXIMISE -> throw PlanMapper.toUnbounded(catalog, unbounded);
            // Impossible en mode fixe : une anomalie du solveur, jamais une réponse métier (D-22, D-73).
            case Unbounded unbounded -> throw new IllegalStateException("unbounded plan in fixed mode: " + unbounded);
        };
    }

    /** Demande du solveur : la requête est supposée valide (validée en amont par l'API). */
    PlanRequest toPlanRequest(PlanRequestDto dto) {
        return useCase.toPlanRequest(toQuery(dto));
    }

    private static PlanQuery toQuery(PlanRequestDto dto) {
        // Les champs portent les mêmes noms des deux côtés : les chemins d'erreur restent ceux du contrat (D-64).
        List<PlanQuery.Target> targets = dto.targets() == null ? null : dto.targets().stream()
                .map(t -> t == null ? null : new PlanQuery.Target(t.itemId(), t.ratePerMinute()))
                .toList();
        List<PlanQuery.Limit> limits = dto.resourceLimits() == null ? null : dto.resourceLimits().stream()
                .map(l -> l == null ? null : new PlanQuery.Limit(l.itemId(), l.ratePerMinute()))
                .toList();
        return new PlanQuery(targets, dto.alternateRecipeIds(), dto.tier(), dto.mode(), limits, dto.mamResearchIds(),
                dto.schematicIds());
    }
}

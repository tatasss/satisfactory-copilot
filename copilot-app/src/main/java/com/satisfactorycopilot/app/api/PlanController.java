package com.satisfactorycopilot.app.api;

import com.satisfactorycopilot.app.api.dto.PlanRequestDto;
import com.satisfactorycopilot.app.api.dto.PlanResponse;
import com.satisfactorycopilot.app.planning.PlanningService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Calcul d'un plan de production (D-17, D-19). */
@RestController
@RequestMapping("/api/plans")
public class PlanController {

    private final PlanningService planningService;

    public PlanController(PlanningService planningService) {
        this.planningService = planningService;
    }

    @PostMapping
    public PlanResponse plan(@RequestBody PlanRequestDto request) {
        return planningService.plan(request);
    }
}

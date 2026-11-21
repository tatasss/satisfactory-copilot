package com.satisfactorycopilot.solver;

import com.satisfactorycopilot.domain.ItemId;
import com.satisfactorycopilot.domain.Rate;

/** Surplus d'un item dans un plan, et ses points AWESOME par minute s'il part au Sink (0 sinon) (S-07). */
public record Surplus(ItemId item, Rate rate, double sinkPointsPerMinute) {
}

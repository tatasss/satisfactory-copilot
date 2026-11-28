package com.satisfactorycopilot.app.planning;

import com.satisfactorycopilot.app.api.dto.ItemDto;

import java.util.List;

/** En mode maximiser, rien ne borne λ ; traduit en 422 {@code /problems/unbounded-plan} par la couche HTTP (D-73). */
public class UnboundedPlanException extends RuntimeException {

    private final transient List<ItemDto> targets;

    /**
     * @param targets objectifs qui peuvent croître sans limite
     * @param detail  explication en français, renvoyée au client
     */
    public UnboundedPlanException(List<ItemDto> targets, String detail) {
        super(detail);
        this.targets = List.copyOf(targets);
    }

    public List<ItemDto> targets() {
        return targets;
    }
}

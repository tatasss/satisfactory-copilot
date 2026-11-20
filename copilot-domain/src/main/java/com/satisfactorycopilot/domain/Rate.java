package com.satisfactorycopilot.domain;

/**
 * Débit en unités <strong>par minute</strong>. Peut être négatif (bilan net d'un item).
 * <p>
 * Type distinct de {@link ItemAmount} (quantité par cycle) pour qu'on ne puisse pas
 * mélanger les deux par erreur.
 */
public record Rate(double perMinute) implements Comparable<Rate> {

    /** Tolérance relative pour comparer deux débits calculés en double. */
    public static final double TOLERANCE = 1e-9;

    public static final Rate ZERO = new Rate(0.0);

    public Rate {
        if (!Double.isFinite(perMinute)) {
            throw new IllegalArgumentException("rate must be finite, got " + perMinute);
        }
    }

    public static Rate perMinute(double value) {
        return new Rate(value);
    }

    /** Débit d'une quantité produite à chaque cycle de {@code cycleSeconds} secondes. */
    public static Rate fromCycle(double quantityPerCycle, double cycleSeconds) {
        if (!(cycleSeconds > 0)) {
            throw new IllegalArgumentException("cycleSeconds must be > 0, got " + cycleSeconds);
        }
        return new Rate(quantityPerCycle * 60.0 / cycleSeconds);
    }

    public Rate plus(Rate other) {
        return new Rate(perMinute + other.perMinute);
    }

    public Rate minus(Rate other) {
        return new Rate(perMinute - other.perMinute);
    }

    public Rate times(double factor) {
        return new Rate(perMinute * factor);
    }

    public Rate negate() {
        return new Rate(-perMinute);
    }

    /** Égalité à {@link #TOLERANCE} près, relative à la magnitude des valeurs. */
    public boolean isCloseTo(Rate other) {
        double scale = Math.max(1.0, Math.max(Math.abs(perMinute), Math.abs(other.perMinute)));
        return Math.abs(perMinute - other.perMinute) <= TOLERANCE * scale;
    }

    public boolean isZero() {
        return isCloseTo(ZERO);
    }

    @Override
    public int compareTo(Rate other) {
        return Double.compare(perMinute, other.perMinute);
    }

    @Override
    public String toString() {
        return perMinute + "/min";
    }
}

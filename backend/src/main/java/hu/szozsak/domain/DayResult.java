package hu.szozsak.domain;

import java.time.LocalDate;

/** A finished day for one player: won, or lost (six misses, or started and abandoned). */
public record DayResult(LocalDate date, boolean won) {
}

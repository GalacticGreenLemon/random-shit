package dev.kinetic.machine;

/** A kinetic connection: {@code other} turns at {@code factor} times the speed of this machine. */
public record Link(Machine other, double factor) {
}

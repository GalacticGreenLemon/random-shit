package dev.kinetic.machine;

import java.util.List;

/** A group of connected kinetic components that all turn together. */
public final class Network {
    public enum State { STOPPED, RUNNING, OVERSTRESSED, JAMMED }

    public static final double DEGREES_PER_TICK_PER_RPM = 360.0 / 60.0 / 20.0;

    final List<Machine> members;
    Machine root;
    double rootSpeed;
    /** How far the root has turned, in degrees. Every member's angle derives from it. */
    double theta;
    double capacity;
    double usage;
    State state = State.STOPPED;
    String problem;

    Network(List<Machine> members) {
        this.members = members;
    }

    public State state() {
        return state;
    }

    public double capacity() {
        return capacity;
    }

    public double usage() {
        return usage;
    }

    public String problem() {
        return problem;
    }

    public int size() {
        return members.size();
    }

    public boolean running() {
        return state == State.RUNNING;
    }

    void advance() {
        if (running()) theta += rootSpeed * DEGREES_PER_TICK_PER_RPM;
    }
}

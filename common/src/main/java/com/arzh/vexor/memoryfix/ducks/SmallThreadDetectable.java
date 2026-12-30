package com.arzh.vexor.memoryfix.ducks;

public interface SmallThreadDetectable {
    byte UNLOCKED = 0;
    byte LOCKED = 1;
    byte CRASHING = 2;

    byte memoryfix$getState();

    void memoryfix$setState(byte newState);
}

package com.arzh.vexor.cullforge.api.config;

public interface ConfigSliderOption<T> {
    T getMin();

    T getMax();

    T getInterval();

    String getStringFormat();
}

package com.arzh.vexor.cullforge.api.config;

import java.util.function.BooleanSupplier;

public record OptionOverride(String reason, BooleanSupplier canChange) {
}

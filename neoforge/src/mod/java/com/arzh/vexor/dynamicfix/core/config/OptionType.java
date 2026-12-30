package com.arzh.vexor.dynamicfix.core.config;

import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;

/** Parses and serialises one kind of configuration option value. */
public abstract class OptionType<T> {
    public static final OptionType<Boolean> BOOLEAN = new OptionType<>() {
        @Override
        public Boolean parse(String text) {
            if ("true".equalsIgnoreCase(text)) {
                return Boolean.TRUE;
            }
            if ("false".equalsIgnoreCase(text)) {
                return Boolean.FALSE;
            }
            throw new IllegalArgumentException(text);
        }

        @Override
        public String serialize(Boolean value) {
            return value.toString();
        }

        @Override
        public Class<Boolean> type() {
            return Boolean.class;
        }
    };

    private static final ConcurrentHashMap<Class<? extends Enum<?>>, OptionType<? extends Enum<?>>>
            ENUM_TYPES = new ConcurrentHashMap<>();

    private OptionType() {
    }

    public abstract Class<T> type();

    public abstract T parse(String text) throws IllegalArgumentException;

    public abstract String serialize(T value);

    @SuppressWarnings("unchecked")
    public static <T extends Enum<T>> OptionType<T> enumType(Class<T> enumClass) {
        return (OptionType<T>) ENUM_TYPES.computeIfAbsent(enumClass,
                key -> enumOptionType((Class<T>) key));
    }

    private static <T extends Enum<T>> OptionType<T> enumOptionType(Class<T> enumClass) {
        return new OptionType<>() {
            @Override
            public T parse(String text) throws IllegalArgumentException {
                return Enum.valueOf(enumClass, text.toUpperCase(Locale.ROOT));
            }

            @Override
            public String serialize(T value) {
                return value.name();
            }

            @Override
            public Class<T> type() {
                return enumClass;
            }
        };
    }
}

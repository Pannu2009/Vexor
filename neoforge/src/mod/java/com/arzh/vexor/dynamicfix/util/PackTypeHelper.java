package com.arzh.vexor.dynamicfix.util;

import net.minecraft.server.packs.PackType;

/** Pack-type classification helpers. */
public class PackTypeHelper {

    /** True for the two pack types vanilla itself defines. */
    public static boolean isVanillaPackType(PackType type) {
        return type == PackType.CLIENT_RESOURCES || type == PackType.SERVER_DATA;
    }
}

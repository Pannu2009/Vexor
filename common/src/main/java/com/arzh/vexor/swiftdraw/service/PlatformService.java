package com.arzh.vexor.swiftdraw.service;

import com.arzh.vexor.swiftdraw.util.ServiceUtil;

import java.nio.file.Path;
import java.util.Optional;

/** Loader-specific services, provided per platform via {@link java.util.ServiceLoader}. */
public interface PlatformService {

    PlatformService INSTANCE = ServiceUtil.load(PlatformService.class);

    Path getConfigDirectory();

    Optional<String> getModVersion(String id);
}

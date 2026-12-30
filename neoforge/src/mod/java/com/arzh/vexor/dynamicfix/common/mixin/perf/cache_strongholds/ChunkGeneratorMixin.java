package com.arzh.vexor.dynamicfix.common.mixin.perf.cache_strongholds;

import com.arzh.vexor.dynamicfix.DynamicFix;
import com.arzh.vexor.dynamicfix.duck.IChunkGenerator;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalRef;
import java.lang.ref.SoftReference;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.Util;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.chunk.ChunkGeneratorStructureState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.placement.ConcentricRingsStructurePlacement;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Concentric-ring (stronghold) placement is a long biome search whose result
 * only depends on the placement settings, biome source and seed. Results are
 * kept in a per-dimension NBT file keyed by a hash of those inputs, so later
 * server starts read positions instead of searching again. A fresh search
 * runs on a throwaway pool sized to leave a couple of cores free.
 */
@Mixin(ChunkGeneratorStructureState.class)
public class ChunkGeneratorMixin implements IChunkGenerator {
    @Shadow
    @Final
    private long concentricRingsSeed;

    @Shadow
    @Final
    private BiomeSource biomeSource;

    @Unique
    private Path dynamicfix$dimensionFolder;

    @Unique
    private MinecraftServer dynamicfix$owningServer;

    @Unique
    private SoftReference<Map<String, List<ChunkPos>>> dynamicfix$positionsByKey =
            new SoftReference<>(null);

    @Unique
    private static final String dynamicfix$CACHE_FILE_NAME = "dynamicfix_stronghold_cache_v2.nbt";

    @Override
    public void dynamicfix$setStrongholdCachePath(Path cachePath, MinecraftServer server) {
        this.dynamicfix$dimensionFolder = cachePath;
        this.dynamicfix$owningServer = server;
    }

    @WrapMethod(method = "generateRingPositions")
    private CompletableFuture<List<ChunkPos>> dynamicfix$serveRingPositions(
            Holder<StructureSet> structureSet,
            ConcentricRingsStructurePlacement placement,
            Operation<CompletableFuture<List<ChunkPos>>> original,
            @Share("threadPool") LocalRef<ExecutorService> searchPoolSlot) {
        MinecraftServer server = this.dynamicfix$owningServer;
        if (server == null || this.dynamicfix$dimensionFolder == null) {
            return original.call(structureSet, placement);
        }
        String key = dynamicfix$keyFor(placement);
        if (key == null) {
            return original.call(structureSet, placement);
        }
        List<ChunkPos> stored = dynamicfix$lookup(key);
        if (stored != null) {
            DynamicFix.LOGGER.debug("Using cached stronghold positions for {}", key);
            return CompletableFuture.completedFuture(List.copyOf(stored));
        }
        ExecutorService searchPool = Executors.newFixedThreadPool(
                Math.max(1, Runtime.getRuntime().availableProcessors() - 2));
        searchPoolSlot.set(searchPool);
        try {
            // Persist on the IO pool once the search lands, unless the server
            // has already stopped in the meantime.
            return original.call(structureSet, placement).thenApplyAsync(positions -> {
                if (server.isRunning()) {
                    dynamicfix$store(key, positions);
                }
                return positions;
            }, Util.ioPool());
        } finally {
            // Shutdown only stops new submissions; the search already queued
            // through the redirect below still runs to completion.
            searchPool.shutdown();
        }
    }

    @Redirect(method = "generateRingPositions",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/Util;backgroundExecutor()Ljava/util/concurrent/ExecutorService;"))
    private ExecutorService dynamicfix$searchExecutor(
            @Share("threadPool") LocalRef<ExecutorService> searchPoolSlot) {
        ExecutorService pool = searchPoolSlot.get();
        return pool != null ? pool : Util.backgroundExecutor();
    }

    /** Hash of everything the ring search outcome depends on, or null if it cannot be encoded. */
    @Unique
    private String dynamicfix$keyFor(ConcentricRingsStructurePlacement placement) {
        RegistryOps<Tag> ops = RegistryOps.create(
                NbtOps.INSTANCE, this.dynamicfix$owningServer.registryAccess());
        String placementText = ConcentricRingsStructurePlacement.CODEC.codec()
                .encodeStart(ops, placement).result().map(Tag::toString).orElse(null);
        String biomeText = BiomeSource.CODEC.encodeStart(ops, this.biomeSource)
                .result().map(Tag::toString).orElse(null);
        if (placementText == null || biomeText == null) {
            DynamicFix.LOGGER.warn("Failed to create cache key for concentric structure placement");
            return null;
        }
        String material = placementText + ";biomes=" + biomeText + ";seed=" + this.concentricRingsSeed;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(material.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException unavailable) {
            return null;
        }
    }

    @Unique
    private synchronized List<ChunkPos> dynamicfix$lookup(String key) {
        return dynamicfix$cacheContents().get(key);
    }

    @Unique
    private synchronized void dynamicfix$store(String key, List<ChunkPos> positions) {
        Map<String, List<ChunkPos>> contents = dynamicfix$cacheContents();
        contents.put(key, List.copyOf(positions));
        this.dynamicfix$positionsByKey = new SoftReference<>(contents);
        dynamicfix$flush(contents);
    }

    /** In-memory copy if it survived GC, otherwise re-read from disk. Callers hold the monitor. */
    @Unique
    private Map<String, List<ChunkPos>> dynamicfix$cacheContents() {
        Map<String, List<ChunkPos>> contents = this.dynamicfix$positionsByKey.get();
        if (contents == null) {
            contents = dynamicfix$readFile();
            this.dynamicfix$positionsByKey = new SoftReference<>(contents);
        }
        return contents;
    }

    @Unique
    private Map<String, List<ChunkPos>> dynamicfix$readFile() {
        Path file = this.dynamicfix$dimensionFolder.resolve(dynamicfix$CACHE_FILE_NAME);
        Map<String, List<ChunkPos>> decoded = new HashMap<>();
        if (!Files.exists(file)) {
            return decoded;
        }
        try {
            CompoundTag root = NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
            for (String key : root.getAllKeys()) {
                if (!root.contains(key, Tag.TAG_INT_ARRAY)) {
                    continue;
                }
                int[] packed = root.getIntArray(key);
                if (packed.length < 2 || (packed.length & 1) != 0) {
                    continue;
                }
                List<ChunkPos> positions = new ArrayList<>(packed.length / 2);
                for (int i = 0; i < packed.length; i += 2) {
                    positions.add(new ChunkPos(packed[i], packed[i + 1]));
                }
                decoded.put(key, positions);
            }
        } catch (Exception failure) {
            DynamicFix.LOGGER.warn("Failed to read stronghold cache, will recompute", failure);
            return new HashMap<>();
        }
        return decoded;
    }

    @Unique
    private void dynamicfix$flush(Map<String, List<ChunkPos>> contents) {
        CompoundTag root = new CompoundTag();
        contents.forEach((key, positions) -> {
            int[] packed = new int[positions.size() * 2];
            for (int i = 0; i < positions.size(); i++) {
                packed[i * 2] = positions.get(i).x;
                packed[i * 2 + 1] = positions.get(i).z;
            }
            root.putIntArray(key, packed);
        });
        try {
            NbtIo.writeCompressed(root,
                    this.dynamicfix$dimensionFolder.resolve(dynamicfix$CACHE_FILE_NAME));
        } catch (Exception failure) {
            DynamicFix.LOGGER.warn("Failed to write stronghold cache", failure);
        }
    }
}

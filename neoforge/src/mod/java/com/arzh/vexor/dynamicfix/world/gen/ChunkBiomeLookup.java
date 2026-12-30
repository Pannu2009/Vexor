package com.arzh.vexor.dynamicfix.world.gen;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.util.LinearCongruentialGenerator;
import net.minecraft.util.Mth;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkAccess;

import java.util.Arrays;
import java.util.function.Function;

/**
 * Precomputes one chunk's quart-resolution biomes plus the Voronoi bias
 * ("fiddle") values, so per-block biome queries become array reads.
 * Positions outside the prepared area fall back to the biome manager.
 * Instances are reusable across chunks; call {@link #dispose()} to release
 * the biome references between uses.
 */
public class ChunkBiomeLookup implements Function<BlockPos, Holder<Biome>> {
    /** BiomeManager shifts positions by this many blocks before quart conversion. */
    private static final int BIOME_OFFSET = 2;

    @SuppressWarnings("unchecked")
    private Holder<Biome>[] cells = new Holder[0];
    private double[] biasX = new double[0];
    private double[] biasY = new double[0];
    private double[] biasZ = new double[0];
    private boolean[] uniformCell = new boolean[0];

    private int originQuartX;
    private int originQuartY;
    private int originQuartZ;
    private int extentX;
    private int extentY;
    private int extentZ;

    private BiomeManager fallbackManager;

    @SuppressWarnings("unchecked")
    public void prepare(BiomeManager.NoiseBiomeSource source, long biomeZoomSeed,
                          ChunkAccess chunk, BiomeManager fallback) {
        int minBlockX = chunk.getPos().getMinBlockX() - BIOME_OFFSET;
        int maxBlockX = chunk.getPos().getMinBlockX() + 15 - BIOME_OFFSET;
        int minBlockZ = chunk.getPos().getMinBlockZ() - BIOME_OFFSET;
        int maxBlockZ = chunk.getPos().getMinBlockZ() + 15 - BIOME_OFFSET;
        int minBlockY = chunk.getMinBuildHeight() - BIOME_OFFSET;
        int maxBlockY = chunk.getMinBuildHeight() + chunk.getHeight() - 1 - BIOME_OFFSET;

        // Each axis spans the quart range of the chunk plus one extra cell,
        // because the Voronoi step also considers the neighbouring quart.
        this.originQuartX = QuartPos.fromBlock(minBlockX);
        this.originQuartY = QuartPos.fromBlock(minBlockY);
        this.originQuartZ = QuartPos.fromBlock(minBlockZ);
        this.extentX = QuartPos.fromBlock(maxBlockX) + 1 - this.originQuartX + 1;
        this.extentY = QuartPos.fromBlock(maxBlockY) + 1 - this.originQuartY + 1;
        this.extentZ = QuartPos.fromBlock(maxBlockZ) + 1 - this.originQuartZ + 1;

        int cellCount = this.extentX * this.extentY * this.extentZ;
        if (this.cells.length < cellCount) {
            this.cells = new Holder[cellCount];
            this.biasX = new double[cellCount];
            this.biasY = new double[cellCount];
            this.biasZ = new double[cellCount];
            this.uniformCell = new boolean[cellCount];
        }

        if (!this.fetchCells(source)) {
            // One biome everywhere: every cell answers directly.
            Arrays.fill(this.uniformCell, 0, cellCount, true);
        } else {
            this.markUniformCells();
            this.computeAllBiases(biomeZoomSeed);
        }
        this.fallbackManager = fallback;
    }

    public void dispose() {
        if (this.fallbackManager == null) {
            return;
        }
        Arrays.fill(this.cells, null); // do not retain biome holders
        this.fallbackManager = null;
    }

    /** Fills the cell grid; returns whether more than one biome was seen. */
    private boolean fetchCells(BiomeManager.NoiseBiomeSource source) {
        Holder<Biome> firstSeen = null;
        boolean multiple = false;
        for (int rx = 0; rx < this.extentX; rx++) {
            for (int rz = 0; rz < this.extentZ; rz++) {
                for (int ry = 0; ry < this.extentY; ry++) {
                    Holder<Biome> biome = source.getNoiseBiome(
                            this.originQuartX + rx, this.originQuartY + ry, this.originQuartZ + rz);
                    this.cells[this.cellIndex(rx, ry, rz)] = biome;
                    if (biome != firstSeen) {
                        if (firstSeen == null) {
                            firstSeen = biome;
                        } else {
                            multiple = true;
                        }
                    }
                }
            }
        }
        return multiple;
    }

    /**
     * A cell is uniform when all eight Voronoi candidates around it share one
     * biome; the winner is then known without any distance maths.
     */
    private void markUniformCells() {
        for (int rx = 0; rx < this.extentX - 1; rx++) {
            for (int rz = 0; rz < this.extentZ - 1; rz++) {
                for (int ry = 0; ry < this.extentY - 1; ry++) {
                    this.uniformCell[this.cellIndex(rx, ry, rz)] = this.candidatesAgree(rx, ry, rz);
                }
            }
        }
    }

    private boolean candidatesAgree(int rx, int ry, int rz) {
        Holder<Biome> reference = this.cells[this.cellIndex(rx, ry, rz)];
        for (int dx = 0; dx <= 1; dx++) {
            for (int dy = 0; dy <= 1; dy++) {
                for (int dz = 0; dz <= 1; dz++) {
                    if (this.cells[this.cellIndex(rx + dx, ry + dy, rz + dz)] != reference) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private void computeAllBiases(long biomeZoomSeed) {
        for (int rx = 0; rx < this.extentX; rx++) {
            for (int rz = 0; rz < this.extentZ; rz++) {
                for (int ry = 0; ry < this.extentY; ry++) {
                    this.computeBias(this.cellIndex(rx, ry, rz), biomeZoomSeed,
                            this.originQuartX + rx, this.originQuartY + ry, this.originQuartZ + rz);
                }
            }
        }
    }

    /** Reproduces BiomeManager's fiddled-distance LCG chain for one cell. */
    private void computeBias(int index, long seed, int x, int y, int z) {
        long state = seed;
        for (int round = 0; round < 2; round++) {
            state = LinearCongruentialGenerator.next(state, x);
            state = LinearCongruentialGenerator.next(state, y);
            state = LinearCongruentialGenerator.next(state, z);
        }
        this.biasX[index] = fiddle(state);
        state = LinearCongruentialGenerator.next(state, seed);
        this.biasY[index] = fiddle(state);
        state = LinearCongruentialGenerator.next(state, seed);
        this.biasZ[index] = fiddle(state);
    }

    private static double fiddle(long state) {
        double fraction = (double) Math.floorMod(state >> 24, 1024) / 1024.0D;
        return (fraction - 0.5D) * 0.9D;
    }

    private int cellIndex(int rx, int ry, int rz) {
        return (rx * this.extentY + ry) * this.extentZ + rz;
    }

    @Override
    public Holder<Biome> apply(BlockPos pos) {
        return this.getBiome(pos);
    }

    public Holder<Biome> getBiome(BlockPos pos) {
        int shiftedX = pos.getX() - BIOME_OFFSET;
        int shiftedY = pos.getY() - BIOME_OFFSET;
        int shiftedZ = pos.getZ() - BIOME_OFFSET;
        int rx = QuartPos.fromBlock(shiftedX) - this.originQuartX;
        int ry = QuartPos.fromBlock(shiftedY) - this.originQuartY;
        int rz = QuartPos.fromBlock(shiftedZ) - this.originQuartZ;

        boolean outside = rx < 0 || rx >= this.extentX - 1
                || ry < 0 || ry >= this.extentY - 1
                || rz < 0 || rz >= this.extentZ - 1;
        if (outside) {
            return this.fallbackManager.getBiome(pos);
        }
        int base = this.cellIndex(rx, ry, rz);
        if (this.uniformCell[base]) {
            return this.cells[base];
        }
        return this.nearestCandidate(shiftedX, shiftedY, shiftedZ, rx, ry, rz);
    }

    private Holder<Biome> nearestCandidate(int shiftedX, int shiftedY, int shiftedZ,
                                             int rx, int ry, int rz) {
        double localX = (double) QuartPos.quartLocal(shiftedX) / 4.0D;
        double localY = (double) QuartPos.quartLocal(shiftedY) / 4.0D;
        double localZ = (double) QuartPos.quartLocal(shiftedZ) / 4.0D;

        int bestIndex = 0;
        double bestDistance = Double.POSITIVE_INFINITY;
        // Candidate order matters for ties: earlier candidates win, matching
        // the strict less-than comparison below.
        for (int candidate = 0; candidate < 8; candidate++) {
            boolean lowX = (candidate & 4) == 0;
            boolean lowY = (candidate & 2) == 0;
            boolean lowZ = (candidate & 1) == 0;
            int index = this.cellIndex(rx + (lowX ? 0 : 1), ry + (lowY ? 0 : 1), rz + (lowZ ? 0 : 1));
            double dx = (lowX ? localX : localX - 1.0D) + this.biasX[index];
            double dy = (lowY ? localY : localY - 1.0D) + this.biasY[index];
            double dz = (lowZ ? localZ : localZ - 1.0D) + this.biasZ[index];
            double distance = Mth.square(dx) + Mth.square(dy) + Mth.square(dz);
            if (distance < bestDistance) {
                bestDistance = distance;
                bestIndex = index;
            }
        }
        return this.cells[bestIndex];
    }
}

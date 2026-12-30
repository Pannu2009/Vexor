package com.arzh.vexor.dynamicfix.resources;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import it.unimi.dsi.fastutil.objects.Object2ObjectOpenHashMap;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.IoSupplier;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * An index over a zip pack's central directory, built by reading only that
 * directory (memory-mapped when possible) instead of opening every entry.
 * Only the pack-type top-level directories (assets, data, ...) are tracked;
 * everything else in the archive is ignored. File entries are remembered as
 * offsets into the central-directory buffer, and names are decoded on demand.
 */
public class ZipPackIndex {
    // End-of-central-directory record layout.
    private static final int END_RECORD_SIGNATURE = 0x06054b50;
    private static final int END_RECORD_SIZE = 22;
    private static final int END_RECORD_DIRECTORY_SIZE_AT = 12;
    private static final int END_RECORD_DIRECTORY_OFFSET_AT = 16;
    private static final int END_RECORD_COMMENT_LENGTH_AT = 20;
    private static final int MAX_COMMENT_LENGTH = 65535;

    // Central-directory file header layout.
    private static final int HEADER_SIGNATURE = 0x02014b50;
    private static final int HEADER_SIZE = 46;
    private static final int HEADER_NAME_LENGTH_AT = 28;
    private static final int HEADER_EXTRA_LENGTH_AT = 30;
    private static final int HEADER_COMMENT_LENGTH_AT = 32;

    private static final IntList NO_FILES = IntList.of();

    /** One directory in the tracked tree. */
    static final class DirNode {
        Map<String, DirNode> subDirectories = new Object2ObjectOpenHashMap<>();
        IntList fileOffsets = NO_FILES;

        DirNode descend(String segment) {
            return subDirectories.computeIfAbsent(segment, name -> new DirNode());
        }

        void rememberFile(int headerOffset) {
            if (fileOffsets == NO_FILES) {
                fileOffsets = new IntArrayList();
            }
            fileOffsets.add(headerOffset);
        }

        /** Trims growable storage and makes the subtree immutable. */
        void freeze() {
            if (fileOffsets instanceof IntArrayList list) {
                list.trim();
            }
            subDirectories = subDirectories.isEmpty() ? Map.of() : Map.copyOf(subDirectories);
            subDirectories.values().forEach(DirNode::freeze);
        }
    }

    /** Central directory bytes; null when the archive has none worth indexing. */
    private final ByteBuffer directory;
    private final Set<String> trackedTopLevelDirs;
    private final DirNode root;

    public ZipPackIndex(Path zipPath) throws IOException {
        this.directory = loadCentralDirectory(zipPath);
        // Read pack types here rather than statically, so loader-registered
        // values added after class loading are still picked up.
        Set<String> topLevel = new HashSet<>();
        for (PackType type : PackType.values()) {
            topLevel.add(type.getDirectory());
        }
        this.trackedTopLevelDirs = Set.copyOf(topLevel);
        this.root = indexEntries();
    }

    // ------------------------------------------------------------------
    // Locating and loading the central directory
    // ------------------------------------------------------------------

    private static SeekableByteChannel openChannel(Path file) throws IOException {
        try {
            return FileChannel.open(file, StandardOpenOption.READ);
        } catch (Exception failure) {
            return Files.newByteChannel(file);
        }
    }

    private static ByteBuffer loadCentralDirectory(Path file) throws IOException {
        try (SeekableByteChannel channel = openChannel(file)) {
            long fileSize = channel.size();
            if (fileSize < END_RECORD_SIZE) {
                return null;
            }
            ByteBuffer tail = readTail(channel, fileSize);
            int endRecordAt = findEndRecord(tail);
            if (endRecordAt < 0) {
                return null;
            }
            long directorySize = Integer.toUnsignedLong(
                    tail.getInt(endRecordAt + END_RECORD_DIRECTORY_SIZE_AT));
            long directoryOffset = Integer.toUnsignedLong(
                    tail.getInt(endRecordAt + END_RECORD_DIRECTORY_OFFSET_AT));
            if (directorySize == 0) {
                return null;
            }
            if (directorySize == 0xFFFFFFFFL || directoryOffset == 0xFFFFFFFFL) {
                throw new IOException("ZIP64 not supported by ZipPackIndex");
            }
            if (directoryOffset > fileSize - directorySize) {
                throw new IOException("Invalid central directory range");
            }
            return readDirectoryBytes(channel, directoryOffset, directorySize);
        }
    }

    private static ByteBuffer readTail(SeekableByteChannel channel, long fileSize) throws IOException {
        int tailSize = (int) Math.min(fileSize, (long) END_RECORD_SIZE + MAX_COMMENT_LENGTH);
        ByteBuffer tail = ByteBuffer.allocate(tailSize).order(ByteOrder.LITTLE_ENDIAN);
        long tailStart = fileSize - tailSize;
        while (tail.hasRemaining()) {
            channel.position(tailStart + tail.position());
            if (channel.read(tail) < 0) {
                break;
            }
        }
        if (tail.hasRemaining()) {
            throw new IOException("Failed to read ZIP tail");
        }
        return tail.flip();
    }

    /** Scans backwards for an end record whose comment length reaches EOF exactly. */
    private static int findEndRecord(ByteBuffer tail) {
        for (int at = tail.limit() - END_RECORD_SIZE; at >= 0; at--) {
            if (tail.getInt(at) != END_RECORD_SIGNATURE) {
                continue;
            }
            int commentLength = Short.toUnsignedInt(tail.getShort(at + END_RECORD_COMMENT_LENGTH_AT));
            if (at + END_RECORD_SIZE + commentLength == tail.limit()) {
                return at;
            }
        }
        return -1;
    }

    private static ByteBuffer readDirectoryBytes(SeekableByteChannel channel, long offset, long size)
            throws IOException {
        if (channel instanceof FileChannel fileChannel) {
            try {
                return fileChannel.map(FileChannel.MapMode.READ_ONLY, offset, size)
                        .order(ByteOrder.LITTLE_ENDIAN);
            } catch (Exception mappingRefused) {
                // Some mounts/containers refuse mmap; fall through to a heap copy.
            }
        }
        ByteBuffer heap = ByteBuffer.allocate((int) size).order(ByteOrder.LITTLE_ENDIAN);
        while (heap.hasRemaining()) {
            channel.position(offset + heap.position());
            if (channel.read(heap) < 0) {
                throw new IOException("Truncated central directory during heap read");
            }
        }
        return heap.flip();
    }

    // ------------------------------------------------------------------
    // Building the directory tree
    // ------------------------------------------------------------------

    private DirNode indexEntries() throws IOException {
        DirNode tree = new DirNode();
        if (directory != null) {
            int cursor = 0;
            while (cursor + HEADER_SIZE <= directory.limit()
                    && directory.getInt(cursor) == HEADER_SIGNATURE) {
                cursor += indexEntry(tree, cursor);
            }
        }
        tree.freeze();
        return tree;
    }

    /** Indexes one header at {@code offset}; returns its total record length. */
    private int indexEntry(DirNode tree, int offset) throws IOException {
        int nameLength = unsignedShortAt(offset + HEADER_NAME_LENGTH_AT);
        int recordLength = HEADER_SIZE + nameLength
                + unsignedShortAt(offset + HEADER_EXTRA_LENGTH_AT)
                + unsignedShortAt(offset + HEADER_COMMENT_LENGTH_AT);
        if (offset + recordLength > directory.limit()) {
            throw new IOException("Truncated central directory");
        }
        String[] segments = entryName(offset, nameLength).split("/", -1);
        DirNode node = walkToDirectory(tree, segments);
        if (node != null && !segments[segments.length - 1].isEmpty()) {
            node.rememberFile(offset);
        }
        return recordLength;
    }

    /**
     * Walks (creating as needed) the directory segments of an entry, or
     * returns null when the entry lives outside every tracked top-level
     * directory. The last segment is the file name and is not walked.
     */
    private DirNode walkToDirectory(DirNode tree, String[] segments) {
        DirNode node = tree;
        boolean insideTrackedTree = false;
        for (int i = 0; i < segments.length - 1; i++) {
            String segment = segments[i];
            if (segment.isEmpty()) {
                continue;
            }
            if (!insideTrackedTree) {
                if (!trackedTopLevelDirs.contains(segment)) {
                    return null;
                }
                insideTrackedTree = true;
            }
            node = node.descend(segment);
        }
        return insideTrackedTree ? node : null;
    }

    private String entryName(int headerOffset, int nameLength) {
        byte[] nameBytes = new byte[nameLength];
        directory.get(headerOffset + HEADER_SIZE, nameBytes);
        return new String(nameBytes, StandardCharsets.UTF_8);
    }

    private int unsignedShortAt(int offset) {
        return Short.toUnsignedInt(directory.getShort(offset));
    }

    /** File name (last path segment) of the entry whose header sits at {@code headerOffset}. */
    String readBasename(int headerOffset) {
        int nameLength = unsignedShortAt(headerOffset + HEADER_NAME_LENGTH_AT);
        byte[] nameBytes = new byte[nameLength];
        directory.get(headerOffset + HEADER_SIZE, nameBytes);
        int nameStart = nameLength;
        while (nameStart > 0 && nameBytes[nameStart - 1] != '/') {
            nameStart--;
        }
        return new String(nameBytes, nameStart, nameLength - nameStart, StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------------
    // Queries
    // ------------------------------------------------------------------

    public Set<String> getTrackedTopLevelDirs() {
        return trackedTopLevelDirs;
    }

    public Set<String> getNamespaces(PackType type) {
        DirNode typeNode = root.subDirectories.get(type.getDirectory());
        if (typeNode == null) {
            return Set.of();
        }
        Set<String> namespaces = new HashSet<>();
        for (String candidate : typeNode.subDirectories.keySet()) {
            if (candidate.equals(candidate.toLowerCase(Locale.ROOT))) {
                namespaces.add(candidate);
            }
        }
        return namespaces;
    }

    /** Whether a file exists at the given path segments, last one being the file name. */
    public boolean hasResource(String... paths) {
        DirNode node = root;
        for (int i = 0; i < paths.length - 1; i++) {
            if (paths[i].isEmpty()) {
                continue;
            }
            node = node.subDirectories.get(paths[i]);
            if (node == null) {
                return false;
            }
        }
        String wanted = paths[paths.length - 1];
        IntList offsets = node.fileOffsets;
        for (int i = 0; i < offsets.size(); i++) {
            if (wanted.equals(readBasename(offsets.getInt(i)))) {
                return true;
            }
        }
        return false;
    }

    public void listResources(PackType type, String namespace, String path,
                              ZipFile zipFile, PackResources.ResourceOutput output) {
        DirNode node = root.subDirectories.get(type.getDirectory());
        if (node == null) {
            return;
        }
        node = node.subDirectories.get(namespace);
        if (node == null) {
            return;
        }
        String resourcePrefix = "";
        if (!path.isEmpty()) {
            for (String segment : path.split("/")) {
                if (segment.isEmpty()) {
                    continue;
                }
                node = node.subDirectories.get(segment);
                if (node == null) {
                    return;
                }
            }
            resourcePrefix = path + "/";
        }
        String entryPrefix = type.getDirectory() + "/" + namespace + "/";
        emitSubtree(node, entryPrefix, resourcePrefix, zipFile, namespace, output);
    }

    private void emitSubtree(DirNode node, String entryPrefix, String resourcePrefix,
                             ZipFile zipFile, String namespace,
                             PackResources.ResourceOutput output) {
        IntList offsets = node.fileOffsets;
        for (int i = 0; i < offsets.size(); i++) {
            String resourcePath = resourcePrefix + readBasename(offsets.getInt(i));
            ResourceLocation location = ResourceLocation.tryBuild(namespace, resourcePath);
            if (location == null) {
                continue;
            }
            ZipEntry entry = zipFile.getEntry(entryPrefix + resourcePath);
            if (entry != null) {
                output.accept(location, IoSupplier.create(zipFile, entry));
            }
        }
        node.subDirectories.forEach((name, child) -> emitSubtree(
                child, entryPrefix, resourcePrefix + name + "/", zipFile, namespace, output));
    }
}

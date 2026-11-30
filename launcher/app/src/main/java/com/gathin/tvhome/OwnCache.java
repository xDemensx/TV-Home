package com.gathin.tvhome;

import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;

/** Inspect/delete only the caller's cache directory, without following links or deleting its root. */
final class OwnCache {
    private static final int MAX_ENTRIES = 10_000;
    static final class Result { long bytes; int files; boolean incomplete; }
    static Result inspect(File directory) throws IOException { return visit(directory, false); }
    static Result clear(File directory) throws IOException { return visit(directory, true); }
    private static Result visit(File directory, boolean clear) throws IOException {
        Path root = directory.toPath();
        if (Files.isSymbolicLink(root)) throw new IOException("Cache root is a symbolic link");
        Result result = new Result();
        if (!Files.exists(root)) return result;
        Files.walkFileTree(root, new SimpleFileVisitor<Path>() {
            int entries;
            private boolean stop() {
                if (++entries > MAX_ENTRIES || Thread.currentThread().isInterrupted()) {
                    result.incomplete = true;
                    return true;
                }
                return false;
            }
            @Override public FileVisitResult preVisitDirectory(Path path, BasicFileAttributes attributes) {
                return stop() ? FileVisitResult.TERMINATE : FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFile(Path path, BasicFileAttributes attributes) {
                if (stop()) return FileVisitResult.TERMINATE;
                long bytes = attributes.isRegularFile() ? attributes.size() : 0;
                try {
                    if (!clear || Files.deleteIfExists(path)) {
                        result.bytes += bytes;
                        result.files++;
                    }
                } catch (IOException failure) { result.incomplete = true; }
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult visitFileFailed(Path path, IOException failure) {
                result.incomplete = true;
                return FileVisitResult.CONTINUE;
            }
            @Override public FileVisitResult postVisitDirectory(Path path, IOException failure) {
                if (failure != null) result.incomplete = true;
                if (clear && !path.equals(root)) {
                    try { Files.deleteIfExists(path); }
                    catch (IOException ignored) { result.incomplete = true; }
                }
                return FileVisitResult.CONTINUE;
            }
        });
        return result;
    }
}

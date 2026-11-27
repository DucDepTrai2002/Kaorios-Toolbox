package com.kousei.kaorios.data;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** Stage and validate before publishing; preserve the previous version on failure. */
public final class AtomicDataFile {
    private AtomicDataFile() {}

    public interface Validator {
        void validate(File file) throws IOException;
    }

    public static void replaceWithMarker(File destination, InputStream input,
                                         File marker, String version) throws IOException {
        replaceWithMarker(destination, input, marker, version, null);
    }

    public static void replaceWithMarker(File destination, InputStream input,
                                         File marker, String version, Validator validator) throws IOException {
        replaceWithMarker(destination, input, marker, version, validator, Long.MAX_VALUE);
    }

    public static void replaceWithMarker(File destination, InputStream input, File marker, String version,
                                         Validator validator, long maxBytes) throws IOException {
        if (marker == null || version == null) {
            replace(destination, input, validator, maxBytes);
            return;
        }
        if ((destination.exists() && !destination.isFile()) || (marker.exists() && !marker.isFile())) {
            throw new IOException("Data or marker destination is not a file");
        }
        File staged = stage(destination, input, validator, maxBytes);
        File stagedMarker = null;
        File backup = null;
        boolean published = false;
        boolean retainBackup = false;
        try {
            try (InputStream value = new ByteArrayInputStream(version.getBytes(StandardCharsets.UTF_8))) {
                stagedMarker = stage(marker, value, null, Long.MAX_VALUE);
            }
            if (destination.isFile()) {
                try (InputStream old = Files.newInputStream(destination.toPath())) {
                    backup = stage(destination, old, null, Long.MAX_VALUE);
                }
            }
            publish(staged, destination);
            published = true;
            // Ordered commit: marker is never ahead of validated data. A crash in between retries safely.
            publish(stagedMarker, marker);
        } catch (IOException error) {
            if (published) {
                try {
                    if (backup != null) publish(backup, destination);
                    else Files.deleteIfExists(destination.toPath());
                } catch (IOException rollbackError) {
                    retainBackup = true;
                    throw new IOException("Data rollback failed; previous data retained in sibling backup");
                }
            }
            throw error;
        } finally {
            Files.deleteIfExists(staged.toPath());
            if (stagedMarker != null) Files.deleteIfExists(stagedMarker.toPath());
            if (backup != null && !retainBackup) Files.deleteIfExists(backup.toPath());
        }
    }

    public static void replace(File destination, InputStream input) throws IOException {
        replace(destination, input, null);
    }

    public static void replace(File destination, InputStream input, Validator validator) throws IOException {
        replace(destination, input, validator, Long.MAX_VALUE);
    }

    public static void replace(File destination, InputStream input, Validator validator, long maxBytes) throws IOException {
        File temporary = stage(destination, input, validator, maxBytes);
        try {
            publish(temporary, destination);
        } finally {
            Files.deleteIfExists(temporary.toPath());
        }
    }

    private static File stage(File destination, InputStream input, Validator validator, long maxBytes) throws IOException {
        File temporary = File.createTempFile(".toolbox-", ".tmp", destination.getAbsoluteFile().getParentFile());
        boolean ready = false;
        try {
            try (FileOutputStream output = new FileOutputStream(temporary)) {
                byte[] buffer = new byte[64 * 1024];
                int count;
                long total = 0;
                while ((count = input.read(buffer)) != -1) {
                    total += count;
                    if (total > maxBytes) throw new KeyboxFailure(KeyboxFailure.Code.RESPONSE_TOO_LARGE);
                    output.write(buffer, 0, count);
                }
                output.getFD().sync();
            }
            if (validator != null) validator.validate(temporary);
            ready = true;
            return temporary;
        } finally {
            if (!ready) Files.deleteIfExists(temporary.toPath());
        }
    }

    private static void publish(File staged, File destination) throws IOException {
        Files.move(staged.toPath(), destination.toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }
}

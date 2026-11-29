package com.gathin.tvhome;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.AtomicFile;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;

/** One bounded, atomic last-track record. Its owner calls both methods serially off the UI thread. */
final class MediaTrackStore {
    private static final int MAGIC = 0x53505453; // SPTS
    private static final int VERSION = 1;
    private static final int HEADER_BYTES = 24;
    private static final int MAX_JSON_BYTES = 64 * 1024;
    private static final int MAX_COVER_BYTES = 1024 * 1024;
    private static final int MAX_EDGE = 512;
    private static final int MAX_FILE_BYTES = HEADER_BYTES + MAX_JSON_BYTES + MAX_COVER_BYTES;
    private final AtomicFile file;

    static final class Entry {
        final String metadataJson;
        final Bitmap cover;

        Entry(String metadataJson, Bitmap cover) {
            this.metadataJson = metadataJson;
            this.cover = cover;
        }
    }

    MediaTrackStore(Context context) {
        file = new AtomicFile(new File(context.getFilesDir(), "media_last_track.bin"));
    }

    /** Called on the same serial IO worker as load/save after a source switch. */
    void clear() { file.delete(); }

    /** Missing, truncated, corrupt or unsupported records are ignored as a whole. */
    Entry load() {
        Bitmap decoded = null;
        try (FileInputStream raw = file.openRead();
                DataInputStream input = new DataInputStream(new BufferedInputStream(raw))) {
            long size = raw.getChannel().size();
            if (size < HEADER_BYTES || size > MAX_FILE_BYTES) return null;
            if (input.readInt() != MAGIC || input.readInt() != VERSION) return null;
            int metadataLength = input.readInt();
            int coverLength = input.readInt();
            long checksum = input.readLong();
            if (metadataLength <= 0 || metadataLength > MAX_JSON_BYTES
                    || coverLength < 0 || coverLength > MAX_COVER_BYTES
                    || size != (long) HEADER_BYTES + metadataLength + coverLength) return null;
            byte[] metadata = new byte[metadataLength];
            byte[] image = new byte[coverLength];
            input.readFully(metadata);
            input.readFully(image);
            if (input.read() != -1 || checksum != checksum(metadata, image)) return null;
            String json = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(metadata)).toString();
            if (coverLength > 0) {
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(image, 0, image.length, bounds);
                if (!validDimensions(bounds.outWidth, bounds.outHeight)) return null;
                bounds.inJustDecodeBounds = false;
                bounds.inScaled = false;
                bounds.inPreferredConfig = Bitmap.Config.ARGB_8888;
                decoded = BitmapFactory.decodeByteArray(image, 0, image.length, bounds);
                if (decoded == null || !validDimensions(decoded.getWidth(), decoded.getHeight())) {
                    if (decoded != null) decoded.recycle();
                    return null;
                }
            }
            return new Entry(json, decoded);
        } catch (IOException | RuntimeException | OutOfMemoryError ignored) {
            if (decoded != null && !decoded.isRecycled()) decoded.recycle();
            return null;
        }
    }

    /** Replaces metadata and cover together; null cover intentionally saves metadata alone. */
    void save(String metadataJson, Bitmap cover) {
        FileOutputStream output = null;
        Bitmap scaled = null;
        try {
            if (metadataJson == null || metadataJson.isEmpty()
                    || metadataJson.length() > MAX_JSON_BYTES) return;
            ByteBuffer encoded = StandardCharsets.UTF_8.newEncoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .encode(CharBuffer.wrap(metadataJson));
            if (encoded.remaining() > MAX_JSON_BYTES) return;
            byte[] metadata = new byte[encoded.remaining()];
            encoded.get(metadata);
            byte[] image = new byte[0];
            if (cover != null) {
                if (cover.isRecycled()) return;
                Bitmap source = cover;
                int width = cover.getWidth(), height = cover.getHeight();
                if (width <= 0 || height <= 0) return;
                if (width > MAX_EDGE || height > MAX_EDGE) {
                    double ratio = MAX_EDGE / (double) Math.max(width, height);
                    int targetWidth = Math.max(1, (int) Math.round(width * ratio));
                    int targetHeight = Math.max(1, (int) Math.round(height * ratio));
                    scaled = Bitmap.createScaledBitmap(cover, targetWidth, targetHeight, true);
                    source = scaled;
                }
                CappedOutputStream bytes = new CappedOutputStream(MAX_COVER_BYTES);
                if (!source.compress(Bitmap.CompressFormat.WEBP, 90, bytes))
                    throw new IOException("Cover encoding failed");
                image = bytes.toByteArray();
                if (image.length == 0) throw new IOException("Empty cover");
            }
            // No part of the prior record is touched until both new payloads are ready.
            output = file.startWrite();
            DataOutputStream data = new DataOutputStream(output);
            data.writeInt(MAGIC);
            data.writeInt(VERSION);
            data.writeInt(metadata.length);
            data.writeInt(image.length);
            data.writeLong(checksum(metadata, image));
            data.write(metadata);
            data.write(image);
            data.flush();
            file.finishWrite(output);
            output = null;
        } catch (IOException | RuntimeException | OutOfMemoryError ignored) {
            if (output != null) {
                try { file.failWrite(output); }
                catch (RuntimeException ignoredCleanupFailure) { }
            }
        } finally {
            if (scaled != null && scaled != cover && !scaled.isRecycled()) scaled.recycle();
        }
    }

    private static boolean validDimensions(int width, int height) {
        return width > 0 && height > 0 && width <= MAX_EDGE && height <= MAX_EDGE;
    }

    private static long checksum(byte[] metadata, byte[] cover) {
        CRC32 crc = new CRC32();
        crc.update(metadata);
        crc.update(cover);
        return crc.getValue();
    }

    private static final class CappedOutputStream extends OutputStream {
        private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        private final int limit;

        CappedOutputStream(int limit) { this.limit = limit; }

        @Override public void write(int value) throws IOException {
            if (bytes.size() >= limit) throw new IOException("Cover too large");
            bytes.write(value);
        }

        @Override public void write(byte[] buffer, int offset, int length) throws IOException {
            if (length > limit - bytes.size()) throw new IOException("Cover too large");
            bytes.write(buffer, offset, length);
        }

        byte[] toByteArray() { return bytes.toByteArray(); }
    }
}

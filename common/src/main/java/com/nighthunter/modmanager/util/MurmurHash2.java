package com.nighthunter.modmanager.util;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * MurmurHash2 implementation for CurseForge fingerprinting.
 * <p>
 * CurseForge uses a "normalized" MurmurHash2 algorithm that strips
 * whitespace bytes (9=tab, 10=LF, 13=CR, 32=space) from the file
 * content before hashing.
 */
public final class MurmurHash2 {
    private static final int SEED = 1;
    private static final int M = 0x5bd1e995;
    private static final int R = 24;

    private MurmurHash2() {}

    /**
     * Computes the CurseForge fingerprint for a file.
     *
     * @param file Path to the file to hash
     * @return The unsigned 32-bit MurmurHash2 value as a long
     * @throws IOException if the file cannot be read
     */
    public static long computeFileHash(Path file) throws IOException {
        byte[] data = Files.readAllBytes(file);
        byte[] normalized = stripWhitespace(data);
        return hash32(normalized, SEED) & 0xFFFFFFFFL;
    }

    /**
     * Strips whitespace bytes from the input data.
     * CurseForge considers bytes 9, 10, 13, and 32 as whitespace.
     */
    private static byte[] stripWhitespace(byte[] data) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(data.length);
        for (byte b : data) {
            if (b != 9 && b != 10 && b != 13 && b != 32) {
                out.write(b);
            }
        }
        return out.toByteArray();
    }

    /**
     * Standard MurmurHash2 32-bit implementation.
     */
    private static int hash32(byte[] data, int seed) {
        int len = data.length;
        int h = seed ^ len;
        int i = 0;

        while (len >= 4) {
            int k = (data[i] & 0xFF)
                  | ((data[i + 1] & 0xFF) << 8)
                  | ((data[i + 2] & 0xFF) << 16)
                  | ((data[i + 3] & 0xFF) << 24);

            k *= M;
            k ^= k >>> R;
            k *= M;

            h *= M;
            h ^= k;

            i += 4;
            len -= 4;
        }

        // Handle remaining bytes
        switch (len) {
            case 3:
                h ^= (data[i + 2] & 0xFF) << 16;
                // fall through
            case 2:
                h ^= (data[i + 1] & 0xFF) << 8;
                // fall through
            case 1:
                h ^= (data[i] & 0xFF);
                h *= M;
        }

        // Finalization
        h ^= h >>> 13;
        h *= M;
        h ^= h >>> 15;

        return h;
    }
}

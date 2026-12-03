package com.yoim.launcher;

import android.util.Log;

import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Stream-friendly ELF64 DT_NEEDED stripper — only reads headers / dynamic segment.
 */
public final class ElfNeededStripper {
    private static final String TAG = "YoimELF";

    private ElfNeededStripper() {}

    public static boolean removeNeeded(String path, String soName) {
        try (RandomAccessFile raf = new RandomAccessFile(path, "rw")) {
            long size = raf.length();
            if (size < 64) {
                Log.w(TAG, "too small " + size);
                return false;
            }

            byte[] ehdr = new byte[64];
            raf.seek(0);
            raf.readFully(ehdr);
            ByteBuffer h = ByteBuffer.wrap(ehdr).order(ByteOrder.LITTLE_ENDIAN);
            if (h.get(0) != 0x7f || h.get(1) != 'E' || h.get(2) != 'L' || h.get(3) != 'F') {
                Log.w(TAG, "not ELF");
                return false;
            }
            if (h.get(4) != 2) {
                Log.w(TAG, "not ELF64");
                return false;
            }

            long e_phoff = h.getLong(32);
            int e_phentsize = h.getShort(54) & 0xffff;
            int e_phnum = h.getShort(56) & 0xffff;

            long dynFoff = -1, dynSize = 0, dynVaddr = -1;
            // Collect PT_LOAD for VA mapping
            long[] loadOff = new long[e_phnum];
            long[] loadVaddr = new long[e_phnum];
            long[] loadFilesz = new long[e_phnum];
            int loadCount = 0;

            for (int i = 0; i < e_phnum; i++) {
                byte[] ph = new byte[e_phentsize];
                raf.seek(e_phoff + (long) i * e_phentsize);
                raf.readFully(ph);
                ByteBuffer p = ByteBuffer.wrap(ph).order(ByteOrder.LITTLE_ENDIAN);
                int p_type = p.getInt(0);
                long p_offset = p.getLong(8);
                long p_vaddr = p.getLong(16);
                long p_filesz = p.getLong(32);
                if (p_type == 1) { // PT_LOAD
                    loadOff[loadCount] = p_offset;
                    loadVaddr[loadCount] = p_vaddr;
                    loadFilesz[loadCount] = p_filesz;
                    loadCount++;
                } else if (p_type == 2) { // PT_DYNAMIC
                    dynFoff = p_offset;
                    dynVaddr = p_vaddr;
                    dynSize = p_filesz;
                }
            }
            if (dynFoff < 0) {
                Log.w(TAG, "no PT_DYNAMIC");
                return false;
            }

            int dynCount = (int) (dynSize / 16);
            byte[] dyn = new byte[(int) dynSize];
            raf.seek(dynFoff);
            raf.readFully(dyn);
            ByteBuffer d = ByteBuffer.wrap(dyn).order(ByteOrder.LITTLE_ENDIAN);

            long strtabAddr = -1;
            for (int i = 0; i < dynCount; i++) {
                long tag = d.getLong(i * 16);
                long val = d.getLong(i * 16 + 8);
                if (tag == 5) strtabAddr = val; // DT_STRTAB
            }
            if (strtabAddr < 0) {
                Log.w(TAG, "no DT_STRTAB");
                return false;
            }

            long strtabOff = -1;
            for (int i = 0; i < loadCount; i++) {
                if (strtabAddr >= loadVaddr[i] && strtabAddr < loadVaddr[i] + loadFilesz[i]) {
                    strtabOff = loadOff[i] + (strtabAddr - loadVaddr[i]);
                    break;
                }
            }
            if (strtabOff < 0) {
                Log.w(TAG, "strtab map failed");
                return false;
            }

            boolean changed = false;
            for (int i = 0; i < dynCount; i++) {
                long tag = d.getLong(i * 16);
                long val = d.getLong(i * 16 + 8);
                if (tag != 1) continue; // DT_NEEDED
                raf.seek(strtabOff + val);
                StringBuilder sb = new StringBuilder();
                int b;
                while ((b = raf.read()) > 0) sb.append((char) b);
                String name = sb.toString();
                if (soName.equals(name)) {
                    d.putLong(i * 16, 0);     // DT_NULL
                    d.putLong(i * 16 + 8, 0);
                    changed = true;
                    Log.i(TAG, "stripped DT_NEEDED " + soName);
                }
            }

            if (!changed) {
                Log.i(TAG, "DT_NEEDED " + soName + " not present");
                return true;
            }

            raf.seek(dynFoff);
            raf.write(dyn);
            Log.i(TAG, "wrote patched dynamic segment");
            return true;
        } catch (Exception e) {
            Log.e(TAG, "strip failed: " + e.getMessage(), e);
            return false;
        }
    }
}

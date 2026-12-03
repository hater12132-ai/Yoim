package com.yoim.launcher;

import android.util.Log;

import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;

/**
 * Minimal ELF64 DT_NEEDED stripper. Removes a named shared-lib dependency so
 * the dynamic linker will not load it (used to drop libmaesdk.so which SIGSEGVs
 * under a non-Mojang package).
 */
public final class ElfNeededStripper {
    private static final String TAG = "YoimELF";

    private ElfNeededStripper() {}

    public static boolean removeNeeded(String path, String soName) {
        try (RandomAccessFile raf = new RandomAccessFile(path, "rw");
             FileChannel ch = raf.getChannel()) {
            long size = raf.length();
            if (size < 64 || size > 200_000_000L) {
                Log.w(TAG, "bad size " + size);
                return false;
            }
            ByteBuffer buf = ByteBuffer.allocate((int) size).order(ByteOrder.LITTLE_ENDIAN);
            ch.read(buf, 0);
            buf.flip();

            // ELF header
            if (buf.get(0) != 0x7f || buf.get(1) != 'E' || buf.get(2) != 'L' || buf.get(3) != 'F') {
                Log.w(TAG, "not ELF");
                return false;
            }
            if (buf.get(4) != 2) { // ELFCLASS64
                Log.w(TAG, "not ELF64");
                return false;
            }

            long e_phoff = buf.getLong(32);
            int e_phentsize = buf.getShort(54) & 0xffff;
            int e_phnum = buf.getShort(56) & 0xffff;

            long dynOff = -1;
            long dynSize = 0;
            for (int i = 0; i < e_phnum; i++) {
                int pos = (int) (e_phoff + (long) i * e_phentsize);
                int p_type = buf.getInt(pos);
                if (p_type == 2) { // PT_DYNAMIC
                    dynOff = buf.getLong(pos + 8);  // p_offset
                    dynSize = buf.getLong(pos + 32); // p_filesz
                    break;
                }
            }
            if (dynOff < 0) {
                Log.w(TAG, "no PT_DYNAMIC");
                return false;
            }

            // Find DT_STRTAB / DT_STRSZ
            long strtabAddr = -1;
            long strsz = -1;
            long dynAddr = -1;
            // Need virt addr of dynamic for VA->file; use p_vaddr from PT_DYNAMIC
            long dynVaddr = -1;
            long dynFoff = dynOff;
            for (int i = 0; i < e_phnum; i++) {
                int pos = (int) (e_phoff + (long) i * e_phentsize);
                int p_type = buf.getInt(pos);
                if (p_type == 2) {
                    dynVaddr = buf.getLong(pos + 16); // p_vaddr
                    dynFoff = buf.getLong(pos + 8);
                    dynSize = buf.getLong(pos + 32);
                    break;
                }
            }

            // First pass: find STRTAB
            int dynCount = (int) (dynSize / 16);
            for (int i = 0; i < dynCount; i++) {
                int pos = (int) (dynFoff + (long) i * 16);
                long tag = buf.getLong(pos);
                long val = buf.getLong(pos + 8);
                if (tag == 5) strtabAddr = val; // DT_STRTAB
                if (tag == 10) strsz = val;     // DT_STRSZ
            }
            if (strtabAddr < 0) {
                Log.w(TAG, "no DT_STRTAB");
                return false;
            }

            // Map VA of strtab to file offset via program headers
            long strtabOff = vaddrToOffset(buf, e_phoff, e_phentsize, e_phnum, strtabAddr);
            if (strtabOff < 0) {
                Log.w(TAG, "strtab vaddr map failed");
                return false;
            }

            boolean changed = false;
            for (int i = 0; i < dynCount; i++) {
                int pos = (int) (dynFoff + (long) i * 16);
                long tag = buf.getLong(pos);
                long val = buf.getLong(pos + 8);
                if (tag != 1) continue; // DT_NEEDED
                int nameOff = (int) (strtabOff + val);
                if (nameOff < 0 || nameOff >= size) continue;
                String name = readCString(buf, nameOff);
                if (soName.equals(name)) {
                    // Turn into DT_NULL so linker ignores it
                    buf.putLong(pos, 0);     // DT_NULL
                    buf.putLong(pos + 8, 0);
                    changed = true;
                    Log.i(TAG, "stripped DT_NEEDED " + soName);
                }
            }

            if (!changed) {
                Log.i(TAG, "DT_NEEDED " + soName + " not present (already clean?)");
                return true;
            }

            ch.position(0);
            buf.position(0);
            ch.write(buf);
            Log.i(TAG, "wrote patched " + path);
            return true;
        } catch (Exception e) {
            Log.e(TAG, "strip failed: " + e.getMessage(), e);
            return false;
        }
    }

    private static long vaddrToOffset(ByteBuffer buf, long e_phoff, int e_phentsize, int e_phnum, long vaddr) {
        for (int i = 0; i < e_phnum; i++) {
            int pos = (int) (e_phoff + (long) i * e_phentsize);
            int p_type = buf.getInt(pos);
            if (p_type != 1) continue; // PT_LOAD
            long p_offset = buf.getLong(pos + 8);
            long p_vaddr = buf.getLong(pos + 16);
            long p_filesz = buf.getLong(pos + 32);
            if (vaddr >= p_vaddr && vaddr < p_vaddr + p_filesz) {
                return p_offset + (vaddr - p_vaddr);
            }
        }
        return -1;
    }

    private static String readCString(ByteBuffer buf, int off) {
        StringBuilder sb = new StringBuilder();
        for (int i = off; i < buf.capacity(); i++) {
            byte b = buf.get(i);
            if (b == 0) break;
            sb.append((char) (b & 0xff));
        }
        return sb.toString();
    }
}

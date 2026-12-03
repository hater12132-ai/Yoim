package com.yoim.launcher;

import android.util.Log;

import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * Redirects a DT_NEEDED entry's soname string in-place so the linker resolves
 * it to an already-loaded safe library (e.g. libmaesdk.so -> libfmod.so).
 * Must NOT insert DT_NULL mid-array (that truncates the dynamic section).
 */
public final class ElfNeededStripper {
    private static final String TAG = "YoimELF";

    private ElfNeededStripper() {}

    /**
     * @param path   ELF file to patch
     * @param soName dependency to redirect (e.g. "libmaesdk.so")
     * @param redirectTo shorter-or-equal soname already loaded (e.g. "libfmod.so")
     */
    public static boolean redirectNeeded(String path, String soName, String redirectTo) {
        if (redirectTo.length() > soName.length()) {
            Log.w(TAG, "redirectTo longer than soName");
            return false;
        }
        try (RandomAccessFile raf = new RandomAccessFile(path, "rw")) {
            long size = raf.length();
            if (size < 64) return false;

            byte[] ehdr = new byte[64];
            raf.seek(0);
            raf.readFully(ehdr);
            ByteBuffer h = ByteBuffer.wrap(ehdr).order(ByteOrder.LITTLE_ENDIAN);
            if (h.get(0) != 0x7f || h.get(1) != 'E' || h.get(2) != 'L' || h.get(3) != 'F' || h.get(4) != 2) {
                Log.w(TAG, "not ELF64");
                return false;
            }

            long e_phoff = h.getLong(32);
            int e_phentsize = h.getShort(54) & 0xffff;
            int e_phnum = h.getShort(56) & 0xffff;

            long dynFoff = -1, dynSize = 0;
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
                if (p_type == 1) {
                    loadOff[loadCount] = p_offset;
                    loadVaddr[loadCount] = p_vaddr;
                    loadFilesz[loadCount] = p_filesz;
                    loadCount++;
                } else if (p_type == 2) {
                    dynFoff = p_offset;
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
                if (d.getLong(i * 16) == 5) { // DT_STRTAB
                    strtabAddr = d.getLong(i * 16 + 8);
                    break;
                }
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
                long nameOff = strtabOff + val;
                raf.seek(nameOff);
                StringBuilder sb = new StringBuilder();
                int b;
                while ((b = raf.read()) > 0) sb.append((char) b);
                String name = sb.toString();
                if (soName.equals(name)) {
                    // Overwrite string in-place with redirectTo + padding NULs
                    byte[] neu = new byte[soName.length() + 1]; // keep same footprint
                    byte[] src = redirectTo.getBytes(StandardCharsets.US_ASCII);
                    System.arraycopy(src, 0, neu, 0, src.length);
                    // rest already 0
                    raf.seek(nameOff);
                    raf.write(neu);
                    changed = true;
                    Log.i(TAG, "redirected DT_NEEDED " + soName + " -> " + redirectTo);
                }
            }

            if (!changed) {
                Log.i(TAG, "DT_NEEDED " + soName + " not present");
                return true;
            }
            Log.i(TAG, "string table patched (dynamic tags untouched)");
            return true;
        } catch (Exception e) {
            Log.e(TAG, "redirect failed: " + e.getMessage(), e);
            return false;
        }
    }

    /** Back-compat entry used by GPM. */
    public static boolean removeNeeded(String path, String soName) {
        // Redirect to libfmod.so which we always load before minecraftpe
        return redirectNeeded(path, soName, "libfmod.so");
    }
}

package com.yoim.launcher;

import android.util.Log;

import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Overwrite JNI_OnLoad entry with aarch64 RET so integrity-heavy libs
 * (PlayFab) can be loaded for their exported symbols without running checks.
 */
final class ElfJniOnLoadNop {
    private static final String TAG = "YoimELF";
    // aarch64: RET = 0xD65F03C0 (little-endian bytes C0 03 5F D6)
    private static final byte[] RET = new byte[] {(byte) 0xC0, 0x03, 0x5F, (byte) 0xD6};

    private ElfJniOnLoadNop() {}

    static boolean nopJniOnLoad(String path) {
        try (RandomAccessFile raf = new RandomAccessFile(path, "rw")) {
            long size = raf.length();
            if (size < 64) return false;
            byte[] hdr = new byte[64];
            raf.readFully(hdr);
            if (hdr[0] != 0x7f || hdr[1] != 'E' || hdr[2] != 'L' || hdr[3] != 'F') return false;
            if (hdr[4] != 2) return false; // ELFCLASS64
            ByteBuffer bb = ByteBuffer.wrap(hdr).order(ByteOrder.LITTLE_ENDIAN);
            long e_shoff = bb.getLong(40);
            int e_shentsize = bb.getShort(58) & 0xffff;
            int e_shnum = bb.getShort(60) & 0xffff;
            int e_shstrndx = bb.getShort(62) & 0xffff;
            if (e_shoff <= 0 || e_shnum <= 0) return false;

            // Read section headers
            byte[] shraw = new byte[e_shnum * e_shentsize];
            raf.seek(e_shoff);
            raf.readFully(shraw);
            ByteBuffer sh = ByteBuffer.wrap(shraw).order(ByteOrder.LITTLE_ENDIAN);

            // Section header string table
            int strOff = e_shstrndx * e_shentsize;
            long sh_offset = sh.getLong(strOff + 24);
            long sh_size = sh.getLong(strOff + 32);
            byte[] shstr = new byte[(int) Math.min(sh_size, 1_000_000)];
            raf.seek(sh_offset);
            raf.readFully(shstr);

            long dynsymOff = 0, dynsymSize = 0, dynsymEnt = 24;
            long dynstrOff = 0, dynstrSize = 0;
            for (int i = 0; i < e_shnum; i++) {
                int base = i * e_shentsize;
                int nameOff = sh.getInt(base);
                int type = sh.getInt(base + 4);
                long offset = sh.getLong(base + 24);
                long ssize = sh.getLong(base + 32);
                long entsize = sh.getLong(base + 56);
                String name = cstring(shstr, nameOff);
                if (".dynsym".equals(name) && type == 11 /* SHT_DYNSYM */) {
                    dynsymOff = offset;
                    dynsymSize = ssize;
                    if (entsize != 0) dynsymEnt = entsize;
                } else if (".dynstr".equals(name) && type == 3 /* SHT_STRTAB */) {
                    dynstrOff = offset;
                    dynstrSize = ssize;
                }
            }
            if (dynsymOff == 0 || dynstrOff == 0) {
                Log.w(TAG, "no dynsym/dynstr in " + path);
                return false;
            }
            byte[] dynstr = new byte[(int) Math.min(dynstrSize, 4_000_000)];
            raf.seek(dynstrOff);
            raf.readFully(dynstr);
            byte[] dynsym = new byte[(int) Math.min(dynsymSize, 8_000_000)];
            raf.seek(dynsymOff);
            raf.readFully(dynsym);
            ByteBuffer sym = ByteBuffer.wrap(dynsym).order(ByteOrder.LITTLE_ENDIAN);
            int nsym = (int) (dynsymSize / dynsymEnt);
            for (int i = 0; i < nsym; i++) {
                int b = (int) (i * dynsymEnt);
                int st_name = sym.getInt(b);
                long st_value = sym.getLong(b + 8);
                int st_info = dynsym[b + 4] & 0xff;
                int bind = st_info >> 4;
                int type = st_info & 0xf;
                if (type != 2 /* STT_FUNC */) continue;
                String name = cstring(dynstr, st_name);
                if ("JNI_OnLoad".equals(name) && st_value > 0) {
                    // For ET_DYN, st_value is typically virtual addr; file offset == vaddr for Android .so
                    long fileOff = st_value;
                    if (fileOff + 4 > size) {
                        Log.w(TAG, "JNI_OnLoad offset OOB: " + fileOff);
                        return false;
                    }
                    raf.seek(fileOff);
                    raf.write(RET);
                    Log.i(TAG, "NOP JNI_OnLoad at 0x" + Long.toHexString(fileOff) + " in " + path);
                    return true;
                }
            }
            Log.w(TAG, "JNI_OnLoad symbol not found in " + path);
            return false;
        } catch (Throwable t) {
            Log.e(TAG, "nopJniOnLoad failed: " + t.getMessage());
            return false;
        }
    }

    private static String cstring(byte[] buf, int off) {
        if (off < 0 || off >= buf.length) return "";
        int e = off;
        while (e < buf.length && buf[e] != 0) e++;
        return new String(buf, off, e - off);
    }
}

package it.radiosmart.radioauto;

import android.content.Context;
import android.content.pm.ApplicationInfo;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Legge l'AndroidManifest.xml (XML binario) dell'APK dell'app radio di sistema
 * e ne estrae attivita', servizi e receiver con le azioni intent dichiarate.
 *
 * E' cosi' che si scoprono i comandi reali accettati dall'app radio
 * (es. "com.imotor.fmam.action.SET_FREQUENCY") senza root.
 */
public final class ApkManifest {

    public static final class Comp {
        public final String type;
        public final String name;
        public final boolean exported;
        public final List<String> actions = new ArrayList<String>();
        public final List<String> categories = new ArrayList<String>();

        Comp(String type, String name, boolean exported) {
            this.type = type;
            this.name = name == null ? "" : name;
            this.exported = exported;
        }
    }

    private ApkManifest() {
    }

    public static String describe(Context c, String pkg) {
        List<Comp> cs = parse(c, pkg);
        if (cs.isEmpty()) {
            return "  (manifest non leggibile)\n";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cs.size(); i++) {
            Comp comp = cs.get(i);
            sb.append("  ").append(comp.type).append(' ').append(comp.name)
                    .append(comp.exported ? " [esportato]" : " [non esportato]").append('\n');
            for (int k = 0; k < comp.actions.size(); k++) {
                sb.append("    action ").append(comp.actions.get(k)).append('\n');
            }
            for (int k = 0; k < comp.categories.size(); k++) {
                sb.append("    category ").append(comp.categories.get(k)).append('\n');
            }
        }
        return sb.toString();
    }

    /** Azioni dei broadcast receiver dell'app radio (le piu' probabili per i comandi). */
    public static List<String> receiverActions(Context c, String pkg) {
        List<String> out = new ArrayList<String>();
        List<Comp> cs = parse(c, pkg);
        for (int i = 0; i < cs.size(); i++) {
            Comp comp = cs.get(i);
            if ("receiver".equals(comp.type)) {
                for (int k = 0; k < comp.actions.size(); k++) {
                    if (out.indexOf(comp.actions.get(k)) < 0) {
                        out.add(comp.actions.get(k));
                    }
                }
            }
        }
        return out;
    }

    private static List<Comp> parse(Context c, String pkg) {
        List<Comp> out = new ArrayList<Comp>();
        byte[] axml = loadManifest(c, pkg);
        if (axml == null) {
            return out;
        }
        try {
            parseChunks(axml, out);
        } catch (Exception ignored) {
        }
        return out;
    }

    private static byte[] loadManifest(Context c, String pkg) {
        ZipInputStream zin = null;
        try {
            ApplicationInfo ai = c.getPackageManager().getApplicationInfo(pkg, 0);
            if (ai == null || ai.sourceDir == null) {
                return null;
            }
            zin = new ZipInputStream(new FileInputStream(new File(ai.sourceDir)));
            ZipEntry ze;
            byte[] buf = new byte[16384];
            while ((ze = zin.getNextEntry()) != null) {
                if (!"AndroidManifest.xml".equals(ze.getName())) {
                    continue;
                }
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                int n;
                while ((n = zin.read(buf)) > 0) {
                    bos.write(buf, 0, n);
                }
                return bos.toByteArray();
            }
        } catch (Exception ignored) {
        } finally {
            if (zin != null) {
                try {
                    zin.close();
                } catch (Exception ignored) {
                }
            }
        }
        return null;
    }

    private static void parseChunks(byte[] d, List<Comp> out) {
        int off = 8;
        String[] strings = null;
        int[] resIds = null;
        ArrayList<String> stack = new ArrayList<String>();
        Comp current = null;
        while (off + 8 <= d.length) {
            int type = u16(d, off);
            int size = u32(d, off + 4);
            if (size <= 0 || off + size > d.length) {
                break;
            }
            if (type == 0x0001) {
                strings = stringPool(d, off);
            } else if (type == 0x0180) {
                int hs = u16(d, off + 2);
                int count = (size - hs) / 4;
                if (count > 0) {
                    resIds = new int[count];
                    for (int i = 0; i < count; i++) {
                        resIds[i] = u32(d, off + hs + i * 4);
                    }
                }
            } else if (type == 0x0102 && strings != null) {
                int hs = u16(d, off + 2);
                String name = str(strings, u32(d, off + 20));
                int attrStart = u16(d, off + hs + 8);
                int attrSize = u16(d, off + hs + 10);
                int attrCount = u16(d, off + hs + 12);
                String compName = null;
                boolean exported = false;
                int base = off + hs + attrStart;
                for (int i = 0; i < attrCount; i++) {
                    int a = base + i * attrSize;
                    if (a + 20 > d.length) {
                        break;
                    }
                    String an = attrName(strings, resIds, u32(d, a + 4));
                    if ("name".equals(an)) {
                        compName = valueStr(strings, resIds, d, a);
                    } else if ("exported".equals(an) && (d[a + 15] & 0xFF) == 0x12) {
                        exported = u32(d, a + 16) != 0;
                    }
                }
                boolean isComp = "activity".equals(name) || "service".equals(name)
                        || "receiver".equals(name);
                if (isComp) {
                    current = new Comp(name, compName, exported);
                    out.add(current);
                } else if ("action".equals(name) && current != null) {
                    String v = attrName(strings, resIds, d, off, hs, attrStart, attrCount, attrSize);
                    if (v != null) {
                        current.actions.add(v);
                    }
                } else if ("category".equals(name) && current != null) {
                    String v = attrName(strings, resIds, d, off, hs, attrStart, attrCount, attrSize);
                    if (v != null) {
                        current.categories.add(v);
                    }
                }
                stack.add(name == null ? "" : name);
            } else if (type == 0x0103) {
                if (!stack.isEmpty()) {
                    String n = stack.remove(stack.size() - 1);
                    if ("activity".equals(n) || "service".equals(n) || "receiver".equals(n)) {
                        current = null;
                    }
                }
            }
            off += size;
        }
    }

    private static String attrName(String[] strings, int[] resIds, int idx) {
        if (idx >= 0x01000000) {
            if (resIds != null) {
                for (int i = 0; i < resIds.length; i++) {
                    if (resIds[i] == idx) {
                        return str(strings, i);
                    }
                }
            }
            return null;
        }
        return str(strings, idx);
    }

    private static String attrName(String[] strings, int[] resIds, byte[] d, int off, int hs,
                                   int attrStart, int attrCount, int attrSize) {
        int base = off + hs + attrStart;
        for (int i = 0; i < attrCount; i++) {
            int a = base + i * attrSize;
            if (a + 20 > d.length) {
                return null;
            }
            String an = attrName(strings, resIds, u32(d, a + 4));
            if ("name".equals(an)) {
                return valueStr(strings, resIds, d, a);
            }
        }
        return null;
    }

    private static String valueStr(String[] strings, int[] resIds, byte[] d, int attrOff) {
        String s = attrName(strings, resIds, u32(d, attrOff + 8));
        if (s != null) {
            return s;
        }
        if ((d[attrOff + 15] & 0xFF) == 0x03) {
            return str(strings, u32(d, attrOff + 16));
        }
        return null;
    }

    private static String str(String[] strings, int idx) {
        if (strings == null || idx < 0 || idx >= strings.length) {
            return null;
        }
        return strings[idx];
    }

    private static String[] stringPool(byte[] d, int off) {
        int count = u32(d, off + 8);
        if (count < 0 || count > 200000) {
            return null;
        }
        int flags = u32(d, off + 16);
        boolean utf8 = (flags & 0x100) != 0;
        int stringsStart = u32(d, off + 20);
        int hs = u16(d, off + 2);
        int base = off + stringsStart;
        String[] out = new String[count];
        for (int i = 0; i < count; i++) {
            int pos = base + u32(d, off + hs + i * 4);
            try {
                if (utf8) {
                    int[] r1 = varint8(d, pos);
                    pos = r1[1];
                    int[] r2 = varint8(d, pos);
                    int blen = r2[0];
                    pos = r2[1];
                    out[i] = new String(d, pos, blen, "UTF-8");
                } else {
                    int len = u16(d, pos);
                    pos += 2;
                    out[i] = new String(d, pos, len * 2, "UTF-16LE");
                }
            } catch (Exception e) {
                out[i] = null;
            }
        }
        return out;
    }

    private static int[] varint8(byte[] d, int pos) {
        int v = d[pos] & 0xFF;
        if ((v & 0x80) != 0) {
            return new int[]{((v & 0x7F) << 8) | (d[pos + 1] & 0xFF), pos + 2};
        }
        return new int[]{v, pos + 1};
    }

    private static int u16(byte[] d, int off) {
        if (off + 2 > d.length) {
            return 0;
        }
        return (d[off] & 0xFF) | ((d[off + 1] & 0xFF) << 8);
    }

    private static int u32(byte[] d, int off) {
        if (off + 4 > d.length) {
            return 0;
        }
        return (d[off] & 0xFF) | ((d[off + 1] & 0xFF) << 8)
                | ((d[off + 2] & 0xFF) << 16) | ((d[off + 3] & 0xFF) << 24);
    }
}

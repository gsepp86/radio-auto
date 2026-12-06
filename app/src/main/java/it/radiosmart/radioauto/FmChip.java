package it.radiosmart.radioauto;

import android.content.Context;
import android.content.SharedPreferences;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Collegamento diretto al chip FM della head unit.
 *
 * La radio di questa autoradio non e' un tuner I2C separato: l'FM fa parte del
 * combo WCN Unisoc UMW2652 (Wi-Fi/BT/GNSS/FM) montato accanto al SoC, pilotato
 * dal driver kernel "fm_drv" (unisocfm) che espone un device a caratteri
 * /dev/fm con gli ioctl della famiglia FM_IOC_MAGIC 0xf5.
 *
 * Questa classe apre quel device, sintonizza in frequenza (10 kHz), fa la
 * ricerca automatica sul chip, legge l'intensita' del segnale e lo stato
 * stereo, e mette in muto l'uscita FM. Se il nodo non e' il driver FM ma un
 * tuner V4L2 (/dev/radio0) il ponte nativo usa l'interfaccia radio V4L2.
 *
 * Se nessun nodo e' utilizzabile (dispositivo diverso, permessi negati,
 * libreria nativa assente) l'app resta in DEMO e l'interfaccia continua a
 * funzionare come prima.
 */
public final class FmChip {

    /** Risultato della ricerca automatica, in MHz; < 0 se non trovata. */
    public interface SeekResult {
        void onSeek(double mhz);
    }

    private static final String PREFS = "radio_prefs";
    private static final String KEY_ENABLED = "chip_enabled";

    private static final int FM_MIN_10K = 8750;
    private static final int FM_MAX_10K = 10800;

    /** Nodi usati dal driver FM (fm_drv e V4L2). */
    static final String[] NODES = {
            "/dev/fm", "/dev/fm0", "/dev/fmradio", "/dev/radiodev", "/dev/sprd_fm",
            "/dev/radio0", "/dev/radio"
    };

    private static final boolean LIB_OK;
    private static boolean tried;
    private static boolean live;
    private static String info = "";
    private static String device = "";
    private static int lastFreq10k = 9710;
    private static ExecutorService worker;

    static {
        boolean ok;
        try {
            System.loadLibrary("fmradio");
            ok = true;
        } catch (Throwable t) {
            ok = false;
        }
        LIB_OK = ok;
    }

    private FmChip() {
    }

    public static boolean libraryLoaded() {
        return LIB_OK;
    }

    public static boolean enabled(Context c) {
        if (c == null) {
            return true;
        }
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getBoolean(KEY_ENABLED, true);
    }

    public static void setEnabled(Context c, boolean on) {
        if (c != null) {
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putBoolean(KEY_ENABLED, on).apply();
        }
        if (on) {
            tried = false;
        } else {
            close();
        }
    }

    public static synchronized boolean isLive() {
        return live;
    }

    public static synchronized boolean wasTried() {
        return tried;
    }

    public static synchronized String deviceName() {
        return device;
    }

    public static synchronized String info() {
        if (live) {
            return info;
        }
        return LIB_OK ? "non collegato" : "libreria nativa assente";
    }

    /** Apre il chip FM (una sola volta per processo, se abilitato). */
    public static synchronized boolean open(Context c) {
        if (live) {
            return true;
        }
        tried = true;
        if (!LIB_OK || !enabled(c)) {
            return false;
        }
        for (int i = 0; i < NODES.length; i++) {
            String p = NODES[i];
            if (!new File(p).exists()) {
                continue;
            }
            int r;
            try {
                r = FmNative.open(p, lastFreq10k);
            } catch (Throwable t) {
                r = -1;
            }
            if (r < 0 && (r == -13 || r == -1)) {
                /* permesso negato: su queste head unit il device e' root:root */
                chmodRoot(p);
                try {
                    r = FmNative.open(p, lastFreq10k);
                } catch (Throwable t) {
                    r = -1;
                }
            }
            if (r < 0) {
                continue;
            }
            live = true;
            device = p;
            try {
                info = FmNative.info();
            } catch (Throwable t) {
                info = p;
            }
            return true;
        }
        return false;
    }

    public static synchronized void close() {
        if (LIB_OK) {
            try {
                FmNative.closeDevice();
            } catch (Throwable ignored) {
            }
        }
        live = false;
        device = "";
        info = "";
    }

    /** Sintonizza in MHz. Restituisce false se il chip non risponde. */
    public static boolean tune(int band, double mhz) {
        if (!live || !LIB_OK || band == Tuner.AM) {
            return false;
        }
        int f10 = (int) Math.round(mhz * 100.0);
        if (f10 < FM_MIN_10K) {
            f10 = FM_MIN_10K;
        }
        if (f10 > FM_MAX_10K) {
            f10 = FM_MAX_10K;
        }
        boolean ok;
        try {
            ok = FmNative.tune(f10) >= 0;
        } catch (Throwable t) {
            ok = false;
        }
        if (ok) {
            lastFreq10k = f10;
        }
        return ok;
    }

    /**
     * Ricerca automatica sul chip, fuori dal thread dell'interfaccia: l'ioctl
     * del driver resta bloccato finche' la stazione non viene trovata.
     */
    public static void seekAsync(final boolean up, final boolean dx, final SeekResult cb) {
        if (!live || !LIB_OK) {
            if (cb != null) {
                cb.onSeek(-1);
            }
            return;
        }
        final int from = lastFreq10k;
        worker().execute(new Runnable() {
            @Override
            public void run() {
                double mhz = -1;
                try {
                    int th = dx ? 6 : 12;
                    int f10 = FmNative.seek(from, up ? 1 : 0, th);
                    if (f10 > 0) {
                        mhz = f10 / 100.0;
                    }
                } catch (Throwable ignored) {
                }
                if (cb != null) {
                    cb.onSeek(mhz);
                }
            }
        });
    }

    /** Intensita' del segnale 0..100, -1 se non leggibile. */
    public static int qualityPercent() {
        if (!live || !LIB_OK) {
            return -1;
        }
        int r;
        try {
            r = FmNative.rssi();
        } catch (Throwable t) {
            return -1;
        }
        if (r < 0) {
            return -1;
        }
        /* il driver riporta il livello in dBuV (0..64 circa) */
        int p = r <= 64 ? Math.round(r * 100f / 60f) : Math.min(100, r);
        return Math.max(0, Math.min(100, p));
    }

    /** true se la stazione corrente e' ricevuta in stereo. */
    public static boolean stereo() {
        if (!live || !LIB_OK) {
            return false;
        }
        try {
            return FmNative.stereo() == 1;
        } catch (Throwable t) {
            return false;
        }
    }

    /** Mette in muto (o ripristina) l'uscita audio del chip FM. */
    public static void mute(boolean on) {
        if (!live || !LIB_OK) {
            return;
        }
        try {
            FmNative.mute(on ? 1 : 0);
        } catch (Throwable ignored) {
        }
    }

    private static synchronized ExecutorService worker() {
        if (worker == null) {
            worker = Executors.newSingleThreadExecutor();
        }
        return worker;
    }

    private static void chmodRoot(String path) {
        Process p = null;
        try {
            p = new ProcessBuilder("su", "-c", "chmod 666 " + path)
                    .redirectErrorStream(true).start();
            p.waitFor();
        } catch (Throwable ignored) {
        } finally {
            if (p != null) {
                p.destroy();
            }
        }
    }

    /** Sezione della diagnostica hardware dedicata al chip FM. */
    public static String probeReport(Context c) {
        StringBuilder sb = new StringBuilder();
        sb.append("Chip FM (UMW2652, combo WCN Unisoc / driver unisocfm):\n");
        sb.append("  libreria nativa: ").append(LIB_OK ? "caricata" : "assente").append('\n');
        sb.append("  stato: ").append(live ? "COLLEGATO" : "non collegato").append('\n');
        if (live) {
            sb.append("  driver: ").append(info).append('\n');
        }
        sb.append("  abilitato: ").append(enabled(c) ? "si" : "no").append('\n');
        sb.append("  dispositivi:\n");
        boolean any = false;
        for (int i = 0; i < NODES.length; i++) {
            File f = new File(NODES[i]);
            if (!f.exists()) {
                continue;
            }
            any = true;
            sb.append("    ").append(NODES[i]).append(' ')
                    .append(f.canRead() ? (f.canWrite() ? "[leggibile+scrivibile]" : "[leggibile]")
                            : "[non accessibile]").append('\n');
        }
        if (!any) {
            sb.append("    (nessun nodo FM: /dev/fm, /dev/radio0, ...)\n");
        }
        sb.append("  moduli kernel:\n").append(kernelModules());
        sb.append("  frequenza corrente: ")
                .append(String.format(Locale.US, "%.2f", lastFreq10k / 100.0)).append(" MHz\n");
        return sb.toString();
    }

    private static String kernelModules() {
        StringBuilder sb = new StringBuilder();
        BufferedReader r = null;
        try {
            r = new BufferedReader(new FileReader("/proc/modules"));
            String line;
            int n = 0;
            while ((line = r.readLine()) != null) {
                String l = line.toLowerCase(Locale.US);
                if (l.contains("fm") || l.contains("wcn") || l.contains("radio")
                        || l.contains("sprd") || l.contains("unisoc")) {
                    sb.append("    ").append(line).append('\n');
                    n++;
                    if (n >= 10) {
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
            sb.append("    (/proc/modules non leggibile)\n");
            return sb.toString();
        } finally {
            if (r != null) {
                try {
                    r.close();
                } catch (Throwable ignored) {
                }
            }
        }
        if (sb.length() == 0) {
            sb.append("    (nessun modulo FM caricato)\n");
        }
        return sb.toString();
    }
}

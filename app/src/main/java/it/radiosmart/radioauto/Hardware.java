package it.radiosmart.radioauto;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.media.AudioDeviceInfo;
import android.media.AudioManager;
import android.os.Build;
import android.os.IBinder;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Collegamento al tuner FM/AM della head unit.
 *
 * Su queste autoradio (RK3326, firmware "auto_rk", MCU IAP90) il tuner non e'
 * esposto da un'API Android pubblica: lo pilota solo l'app radio di sistema,
 * che parla con la MCU. Questa classe:
 *
 *  - individua l'app radio di sistema installata e i suoi componenti;
 *  - invia i comandi di sintonia (broadcast) all'app selezionata;
 *  - produce una diagnostica completa (proprieta' di build, root, dispositivi
 *    seriali, app radio con servizi esportati, uscite audio) da inviare allo
 *    sviluppatore per completare il collegamento.
 *
 * Senza una radio selezionata l'interfaccia resta in modalita' DEMO.
 */
public final class Hardware {

    private static final String PREFS = "radio_prefs";
    private static final String KEY_PKG = "hw_pkg";
    private static final String KEY_ACT = "hw_act";

    public static final class Target {
        public final String pkg;
        public final String label;
        public final String activity;

        Target(String pkg, String label, String activity) {
            this.pkg = pkg;
            this.label = label;
            this.activity = activity == null ? "" : activity;
        }
    }

    private Hardware() {
    }

    // ------------------------------------------------------------------
    // Scelta della radio di sistema
    // ------------------------------------------------------------------

    public static List<Target> findRadioApps(Context c) {
        List<Target> out = new ArrayList<Target>();
        PackageManager pm = c.getPackageManager();
        List<PackageInfo> all;
        try {
            all = pm.getInstalledPackages(PackageManager.GET_ACTIVITIES | PackageManager.GET_SERVICES);
        } catch (Exception e) {
            return out;
        }
        if (all == null) {
            return out;
        }
        String self = c.getPackageName();
        for (int i = 0; i < all.size(); i++) {
            PackageInfo pi = all.get(i);
            if (pi == null || pi.packageName == null || pi.packageName.equals(self)) {
                continue;
            }
            String pn = pi.packageName.toLowerCase(Locale.US);
            String label;
            try {
                label = String.valueOf(pi.applicationInfo.loadLabel(pm));
            } catch (Exception e) {
                label = pi.packageName;
            }
            String ll = label.toLowerCase(Locale.US);
            boolean match = pn.contains("radio") || pn.contains(".fm") || pn.contains("fmradio")
                    || pn.contains("tuner") || pn.contains("jancar") || pn.contains("microntek")
                    || pn.contains("micritek") || pn.contains("syu") || pn.contains("mcu")
                    || ll.contains("radio") || ll.contains(" fm");
            if (!match) {
                continue;
            }
            String act = "";
            try {
                Intent li = pm.getLaunchIntentForPackage(pi.packageName);
                if (li != null && li.getComponent() != null) {
                    act = li.getComponent().getClassName();
                }
            } catch (Exception ignored) {
            }
            out.add(new Target(pi.packageName, label, act));
        }
        Collections.sort(out, new Comparator<Target>() {
            @Override
            public int compare(Target a, Target b) {
                return a.pkg.compareTo(b.pkg);
            }
        });
        return out;
    }

    public static void select(Context c, Target t) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (t == null) {
            p.edit().remove(KEY_PKG).remove(KEY_ACT).apply();
        } else {
            p.edit().putString(KEY_PKG, t.pkg).putString(KEY_ACT, t.activity).apply();
        }
    }

    public static void clear(Context c) {
        select(c, null);
    }

    public static Target selected(Context c) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String pkg = p.getString(KEY_PKG, null);
        if (pkg == null || pkg.length() == 0) {
            return null;
        }
        String act = p.getString(KEY_ACT, "");
        String label = pkg;
        try {
            PackageManager pm = c.getPackageManager();
            label = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)));
        } catch (Exception ignored) {
        }
        return new Target(pkg, label, act);
    }

    // ------------------------------------------------------------------
    // Comandi
    // ------------------------------------------------------------------

    /** Invia la sintonia all'app radio di sistema usando le azioni del suo manifest. */
    public static boolean sendTune(Context c, Target t, int band, double freq) {
        if (t == null) {
            return false;
        }
        int khz = band == Tuner.AM ? (int) Math.round(freq) : (int) Math.round(freq * 1000.0);
        int bandCode = band == Tuner.AM ? 1 : 0;
        boolean sent = false;
        List<String> actions = ApkManifest.receiverActions(c, t.pkg);
        for (int i = 0; i < actions.size(); i++) {
            sent = sendOne(c, t.pkg, actions.get(i), khz, bandCode) || sent;
        }
        if (actions.isEmpty()) {
            String[] fallback = {
                    t.pkg + ".SET_FREQUENCY",
                    t.pkg + ".TUNE",
                    t.pkg + ".action.SET_FREQUENCY"
            };
            for (int i = 0; i < fallback.length; i++) {
                sent = sendOne(c, t.pkg, fallback[i], khz, bandCode) || sent;
            }
        }
        return sent;
    }

    private static boolean sendOne(Context c, String pkg, String action, int khz, int bandCode) {
        boolean ok = false;
        String[] k = {"frequency", "freq", "freqKHz", "frequencyMHz", "value"};
        for (int i = 0; i < k.length; i++) {
            try {
                Intent b = new Intent(action);
                b.setPackage(pkg);
                if (k[i].endsWith("MHz")) {
                    b.putExtra(k[i], (double) khz / 1000.0);
                } else {
                    b.putExtra(k[i], khz);
                }
                b.putExtra("band", bandCode);
                c.sendBroadcast(b);
                ok = true;
            } catch (Exception ignored) {
            }
        }
        return ok;
    }

    /** Apre l'app radio di sistema. */
    public static boolean launch(Context c, Target t) {
        if (t == null) {
            return false;
        }
        try {
            Intent i;
            if (t.activity.length() > 0) {
                i = new Intent();
                i.setComponent(new ComponentName(t.pkg, t.activity));
            } else {
                i = c.getPackageManager().getLaunchIntentForPackage(t.pkg);
            }
            if (i == null) {
                return false;
            }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            c.startActivity(i);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // ------------------------------------------------------------------
    // Diagnostica
    // ------------------------------------------------------------------

    public static String buildReport(Context c) {
        StringBuilder sb = new StringBuilder();
        sb.append("Radio Auto - diagnostica hardware\n\n");
        sb.append("Modello: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n');
        sb.append("Device: ").append(Build.DEVICE).append(" / ").append(Build.BOARD).append('\n');
        sb.append("Android: ").append(Build.VERSION.RELEASE).append("  SDK ").append(Build.VERSION.SDK_INT).append('\n');
        sb.append("Build: ").append(Build.DISPLAY).append('\n');
        sb.append("Fingerprint: ").append(Build.FINGERPRINT).append('\n');
        sb.append("ABI: ").append(Build.SUPPORTED_ABIS.length > 0 ? Build.SUPPORTED_ABIS[0] : "-").append('\n');
        Target sel = selected(c);
        sb.append("Radio collegata: ").append(sel == null ? "nessuna (DEMO)" : sel.pkg).append("\n\n");

        sb.append("Root: ").append(hasRoot() ? "disponibile" : "non disponibile").append('\n');
        sb.append("Accessibilita': ").append(RadioA11y.isConnected() ? "attiva" : "spenta");
        if (RadioA11y.isConnected() && RadioA11y.lastFreq().length() > 0) {
            sb.append("  (frequenza a schermo ").append(RadioA11y.lastFreq()).append(")");
        }
        sb.append("\n\n");

        sb.append("Proprieta' di sistema:\n");
        sb.append(props());

        sb.append("\nDispositivi in /dev:\n");
        sb.append(serialDevices());

        sb.append('\n');
        sb.append(packagesReport(c));

        sb.append("\nManifest dell'app radio (azioni):\n");
        List<Target> apps = findRadioApps(c);
        Target selApp = selected(c);
        boolean listed = false;
        for (int i = 0; i < apps.size(); i++) {
            String p = apps.get(i).pkg;
            sb.append("* ").append(p).append('\n');
            sb.append(ApkManifest.describe(c, p));
            if (selApp != null && selApp.pkg.equals(p)) {
                listed = true;
            }
        }
        if (selApp != null && !listed) {
            sb.append("* ").append(selApp.pkg).append(" (selezionata)\n");
            sb.append(ApkManifest.describe(c, selApp.pkg));
        }

        sb.append("\nServizi radio (bind):\n");
        sb.append(servicesReport(c));

        sb.append('\n');
        sb.append(FmChip.probeReport(c));

        sb.append('\n');
        sb.append(audioReport(c));
        return sb.toString();
    }

    private static String servicesReport(Context c) {
        StringBuilder sb = new StringBuilder();
        PackageManager pm = c.getPackageManager();
        List<PackageInfo> all;
        try {
            all = pm.getInstalledPackages(PackageManager.GET_SERVICES);
        } catch (Exception e) {
            return "  (lettura servizi non riuscita)\n";
        }
        int tried = 0;
        for (int i = 0; i < all.size(); i++) {
            PackageInfo pi = all.get(i);
            if (pi == null || pi.services == null) {
                continue;
            }
            String pn = pi.packageName == null ? "" : pi.packageName.toLowerCase(Locale.US);
            boolean pkgInteresting = pn.contains("radio") || pn.contains("tuner") || pn.contains("mcu")
                    || pn.contains("jancar") || pn.contains("car");
            for (int k = 0; k < pi.services.length; k++) {
                ServiceInfo si = pi.services[k];
                if (si == null || !si.exported || si.name == null) {
                    continue;
                }
                String sn = si.name.toLowerCase(Locale.US);
                boolean interesting = pkgInteresting || sn.contains("radio") || sn.contains("fm")
                        || sn.contains("tuner");
                if (!interesting) {
                    continue;
                }
                if (tried >= 8) {
                    sb.append("  (limite di 8 servizi raggiunto)\n");
                    return sb.toString();
                }
                tried++;
                sb.append("  ").append(pi.packageName).append('/').append(si.name)
                        .append(" -> ").append(probeService(c, pi.packageName, si.name)).append('\n');
            }
        }
        if (tried == 0) {
            sb.append("  (nessun servizio radio esportato)\n");
        }
        return sb.toString();
    }

    private static String probeService(Context c, String pkg, String svc) {
        final CountDownLatch latch = new CountDownLatch(1);
        final StringBuilder out = new StringBuilder("nessuna risposta");
        Intent i = new Intent();
        i.setComponent(new ComponentName(pkg, svc));
        ServiceConnection conn = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder binder) {
                String d;
                try {
                    d = binder.getInterfaceDescriptor();
                } catch (Exception e) {
                    d = "(descriptor non leggibile)";
                }
                if (d == null) {
                    d = "(nessun descriptor)";
                }
                out.setLength(0);
                out.append("ok  ").append(d);
                latch.countDown();
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
            }
        };
        boolean bound;
        try {
            bound = c.bindService(i, conn, Context.BIND_AUTO_CREATE);
        } catch (Exception e) {
            return "errore bind";
        }
        if (!bound) {
            return "bind rifiutato";
        }
        try {
            latch.await(400L, TimeUnit.MILLISECONDS);
        } catch (Exception ignored) {
        }
        try {
            c.unbindService(conn);
        } catch (Exception ignored) {
        }
        return out.toString();
    }

    public static boolean hasRoot() {
        String out = exec("su", "-c", "id");
        return out.contains("uid=0");
    }

    private static String props() {
        String all = exec("getprop");
        StringBuilder sb = new StringBuilder();
        String[] lines = all.split("\n");
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i].toLowerCase(Locale.US);
            if (l.contains("radio") || l.contains("mcu") || l.contains("fm") || l.contains("car")
                    || l.contains("board") || l.contains("chip") || l.contains("hardware")
                    || l.contains("model") || l.contains("build.display")) {
                sb.append("  ").append(lines[i]).append('\n');
            }
        }
        if (sb.length() == 0) {
            sb.append("  (nessuna proprieta' utile)\n");
        }
        return sb.toString();
    }

    private static String serialDevices() {
        StringBuilder sb = new StringBuilder();
        File dev = new File("/dev");
        String[] names = dev.list();
        if (names == null) {
            return "  (/dev non leggibile)\n";
        }
        java.util.Arrays.sort(names);
        boolean any = false;
        for (int i = 0; i < names.length; i++) {
            String n = names[i];
            if (n == null) {
                continue;
            }
            String ln = n.toLowerCase(Locale.US);
            boolean interesting = ln.startsWith("tty") || ln.contains("radio") || ln.startsWith("fm")
                    || ln.contains("sound") || ln.contains("snd");
            if (!interesting) {
                continue;
            }
            File f = new File(dev, n);
            String mode = f.canRead() ? (f.canWrite() ? "[leggibile+scrivibile]" : "[leggibile]")
                    : (f.canWrite() ? "[scrivibile]" : "[non accessibile]");
            sb.append("  ").append(n).append("  ").append(mode).append('\n');
            any = true;
        }
        if (!any) {
            sb.append("  (nessun dispositivo seriale visibile)\n");
        }
        return sb.toString();
    }

    private static String packagesReport(Context c) {
        StringBuilder sb = new StringBuilder();
        PackageManager pm = c.getPackageManager();
        List<PackageInfo> all;
        try {
            all = pm.getInstalledPackages(PackageManager.GET_ACTIVITIES | PackageManager.GET_SERVICES
                    | PackageManager.GET_PERMISSIONS);
        } catch (Exception e) {
            return "App radio: (lettura pacchetti non riuscita)\n";
        }
        List<Target> ts = findRadioApps(c);
        sb.append("App radio / FM rilevate (").append(ts.size()).append("):\n");
        if (ts.isEmpty()) {
            sb.append("  (nessuna)\n");
        }
        for (int i = 0; i < ts.size(); i++) {
            Target t = ts.get(i);
            sb.append("\n* ").append(t.label).append("  [").append(t.pkg).append("]\n");
            sb.append("  activity: ").append(t.activity.length() == 0 ? "-" : t.activity).append('\n');
            PackageInfo pi = null;
            for (int k = 0; k < all.size(); k++) {
                PackageInfo p = all.get(k);
                if (p != null && t.pkg.equals(p.packageName)) {
                    pi = p;
                    break;
                }
            }
            if (pi == null) {
                continue;
            }
            if (pi.services != null) {
                for (int k = 0; k < pi.services.length; k++) {
                    ServiceInfo si = pi.services[k];
                    if (si == null) {
                        continue;
                    }
                    if (si.exported) {
                        sb.append("  service esportato: ").append(si.name).append('\n');
                    }
                }
            }
            if (pi.activities != null) {
                for (int k = 0; k < pi.activities.length; k++) {
                    ActivityInfo ai = pi.activities[k];
                    if (ai == null || !ai.exported) {
                        continue;
                    }
                    String an = ai.name.toLowerCase(Locale.US);
                    if (an.contains("radio") || an.contains("main") || an.contains("tuner")) {
                        sb.append("  activity esportata: ").append(ai.name).append('\n');
                    }
                }
            }
            if (pi.requestedPermissions != null) {
                for (int k = 0; k < pi.requestedPermissions.length; k++) {
                    String p = pi.requestedPermissions[k];
                    if (p == null) {
                        continue;
                    }
                    String lp = p.toLowerCase(Locale.US);
                    if (lp.contains("system_alert") || lp.contains("hardware") || lp.contains("serial")
                            || lp.contains("root") || lp.contains("fm")) {
                        sb.append("  permesso: ").append(p).append('\n');
                    }
                }
            }
        }
        return sb.toString();
    }

    private static String audioReport(Context c) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (am == null) {
            return "Audio: (AudioManager non disponibile)\n";
        }
        StringBuilder sb = new StringBuilder();
        try {
            AudioDeviceInfo[] outs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS);
            sb.append("Uscite audio (").append(outs.length).append("):\n");
            for (int i = 0; i < outs.length; i++) {
                AudioDeviceInfo d = outs[i];
                sb.append("  tipo ").append(d.getType()).append("  ").append(d.getProductName()).append('\n');
            }
        } catch (Exception e) {
            sb.append("Audio: (lettura non riuscita)\n");
        }
        return sb.toString();
    }

    private static String exec(String... cmd) {
        StringBuilder sb = new StringBuilder();
        Process p = null;
        BufferedReader r = null;
        try {
            p = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            r = new BufferedReader(new InputStreamReader(p.getInputStream()));
            String line;
            long end = System.currentTimeMillis() + 2500;
            while (System.currentTimeMillis() < end && (line = r.readLine()) != null) {
                sb.append(line).append('\n');
            }
        } catch (Exception e) {
            sb.append("(errore: ").append(e.getClass().getSimpleName()).append(")\n");
        } finally {
            try {
                if (r != null) {
                    r.close();
                }
            } catch (Exception ignored) {
            }
            if (p != null) {
                p.destroy();
            }
        }
        return sb.toString();
    }
}

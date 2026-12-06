package it.radiosmart.radioauto;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Servizio di accessibilita' che legge e comanda l'app radio di sistema
 * (com.imotor.fmam) quando non esiste un'API: legge la frequenza mostrata a
 * schermo e puo' premere i suoi controlli.
 *
 * Va attivato dall'utente in Impostazioni > Accessibilita' > Radio Auto.
 */
public class RadioA11y extends AccessibilityService {

    private static final Pattern FM = Pattern.compile(
            "(?:8[7-9]|9\\d|10[0-8])[.,]\\d{1,2}"
                    + "|" + "(?:8[7-9]|9\\d|10[0-8])\\d{1,2}");

    private static volatile RadioA11y instance;
    private static volatile String lastFreq = "";

    public static boolean isConnected() {
        return instance != null;
    }

    public static String lastFreq() {
        return lastFreq;
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
    }

    @Override
    public void onDestroy() {
        instance = null;
        super.onDestroy();
    }

    @Override
    public void onInterrupt() {
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null || e.getPackageName() == null) {
            return;
        }
        String pkg = e.getPackageName().toString();
        if (!pkg.startsWith("com.imotor")) {
            return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) {
            return;
        }
        String f = scanFreq(root, 0);
        if (f != null) {
            lastFreq = f.replace(',', '.');
        }
    }

    private String scanFreq(AccessibilityNodeInfo n, int depth) {
        if (n == null || depth > 14) {
            return null;
        }
        CharSequence t = n.getText();
        if (t != null) {
            Matcher m = FM.matcher(t);
            if (m.find()) {
                return m.group();
            }
        }
        CharSequence d = n.getContentDescription();
        if (d != null) {
            Matcher m = FM.matcher(d);
            if (m.find()) {
                return m.group();
            }
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            String r = scanFreq(n.getChild(i), depth + 1);
            if (r != null) {
                return r;
            }
        }
        return null;
    }

    /** Preme il controllo di ricerca (seek) della radio di sistema. */
    public static String clickSeek(boolean up) {
        if (up) {
            return click("seek+", "seek +", "seek up", "scan up", "avanti", "successiva", "next station");
        }
        return click("seek-", "seek -", "seek down", "scan down", "indietro", "precedente", "previous station");
    }

    /** Testo dell'albero dei controlli della radio di sistema (per la diagnostica). */
    public static String dump() {
        if (instance == null) {
            return "(servizio accessibilita' non attivo)\n";
        }
        AccessibilityNodeInfo root = instance.getRootInActiveWindow();
        if (root == null) {
            return "(nessuna finestra attiva: apri prima la radio di sistema)\n";
        }
        StringBuilder sb = new StringBuilder();
        sb.append("finestra: ").append(root.getPackageName()).append('\n');
        sb.append("frequenza letta: ").append(lastFreq.length() == 0 ? "-" : lastFreq).append("\n\n");
        dumpNode(root, sb, 0);
        return sb.toString();
    }

    private static void dumpNode(AccessibilityNodeInfo n, StringBuilder sb, int depth) {
        if (n == null || depth > 12) {
            return;
        }
        sb.append("  ");
        for (int i = 0; i < depth; i++) {
            sb.append(' ');
        }
        sb.append(n.getClassName());
        CharSequence t = n.getText();
        if (t != null && t.length() > 0) {
            sb.append("  text=\"").append(t).append('"');
        }
        CharSequence d = n.getContentDescription();
        if (d != null && d.length() > 0) {
            sb.append("  desc=\"").append(d).append('"');
        }
        if (n.isClickable()) {
            sb.append("  [cliccabile]");
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            sb.append("  ").append(r.left).append(',').append(r.top)
                    .append(',').append(r.right).append(',').append(r.bottom);
        }
        sb.append('\n');
        for (int i = 0; i < n.getChildCount(); i++) {
            dumpNode(n.getChild(i), sb, depth + 1);
        }
    }

    /** Preme il primo controllo con testo/descrizione che contiene uno dei valori. */
    public static String click(String... candidates) {
        if (instance == null) {
            return "servizio accessibilita' non attivo";
        }
        AccessibilityNodeInfo root = instance.getRootInActiveWindow();
        if (root == null) {
            return "nessuna finestra attiva";
        }
        for (int i = 0; i < candidates.length; i++) {
            AccessibilityNodeInfo n = find(root, candidates[i].toLowerCase(Locale.US), 0);
            if (n != null) {
                boolean ok = n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                return (ok ? "premuto \"" : "trovato \"" ) + candidates[i] + (ok ? "\"" : "\" ma non premibile");
            }
        }
        return "controllo non trovato";
    }

    private static AccessibilityNodeInfo find(AccessibilityNodeInfo n, String c, int depth) {
        if (n == null || depth > 14) {
            return null;
        }
        CharSequence t = n.getText();
        CharSequence d = n.getContentDescription();
        boolean hit = (t != null && t.toString().toLowerCase(Locale.US).contains(c))
                || (d != null && d.toString().toLowerCase(Locale.US).contains(c));
        if (hit && n.isClickable()) {
            return n;
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo r = find(n.getChild(i), c, depth + 1);
            if (r != null) {
                return r;
            }
        }
        return null;
    }

    /** Tocca un punto dello schermo (per pulsanti senza testo). */
    public static boolean tap(int x, int y) {
        if (instance == null) {
            return false;
        }
        try {
            Path p = new Path();
            p.moveTo(x, y);
            GestureDescription g = new GestureDescription.Builder()
                    .addStroke(new GestureDescription.StrokeDescription(p, 0L, 60L))
                    .build();
            return instance.dispatchGesture(g, null, null);
        } catch (Exception e) {
            return false;
        }
    }

    /** Elenco compatto dei controlli premibili (per la mappatura). */
    public static List<String> clickables() {
        List<String> out = new ArrayList<String>();
        if (instance == null) {
            return out;
        }
        AccessibilityNodeInfo root = instance.getRootInActiveWindow();
        if (root != null) {
            collect(root, out, 0);
        }
        return out;
    }

    private static void collect(AccessibilityNodeInfo n, List<String> out, int depth) {
        if (n == null || depth > 14 || out.size() > 60) {
            return;
        }
        if (n.isClickable()) {
            CharSequence t = n.getText();
            CharSequence d = n.getContentDescription();
            Rect r = new Rect();
            n.getBoundsInScreen(r);
            out.add((t == null ? "" : t.toString())
                    + (d == null ? "" : (" / " + d))
                    + "  @ " + r.left + ',' + r.top + ',' + r.right + ',' + r.bottom);
        }
        for (int i = 0; i < n.getChildCount(); i++) {
            collect(n.getChild(i), out, depth + 1);
        }
    }
}

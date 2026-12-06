package it.radiosmart.radioauto;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

public class MainActivity extends Activity {

    private RadioView radio;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        radio = new RadioView(this);
        setContentView(radio);
        hideSystemUi();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) {
            hideSystemUi();
            if (radio != null) {
                radio.refreshHardware();
            }
        }
    }

    private void hideSystemUi() {
        View decor = getWindow().getDecorView();
        decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override
    protected void onDestroy() {
        FmChip.close();
        super.onDestroy();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            radio.nudgeVolume(5);
            return true;
        }
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            radio.nudgeVolume(-5);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    // ------------------------------------------------------------------
    // Pannello hardware
    // ------------------------------------------------------------------

    public void showHardwarePanel() {
        final boolean chip = FmChip.isLive();
        final String[] items = {
                chip ? "Scollega chip FM (UMW2652)" : "Collega chip FM (UMW2652)",
                "Scegli la radio di sistema...",
                "Apri la radio di sistema",
                "Diagnostica hardware",
                "Controlli app radio (accessibilita')",
                "Modalita' demo (nessun collegamento)"
        };
        new AlertDialog.Builder(this)
                .setTitle("Hardware radio")
                .setItems(items, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        if (which == 0) {
                            toggleChip();
                        } else if (which == 1) {
                            pickRadioApp();
                        } else if (which == 2) {
                            openStock();
                        } else if (which == 3) {
                            runDiagnostics();
                        } else if (which == 4) {
                            showA11yPanel();
                        } else {
                            Hardware.clear(MainActivity.this);
                            radio.refreshHardware();
                        }
                    }
                })
                .setNegativeButton("Chiudi", null)
                .show();
    }

    /** Collega o scollega il chip FM (UMW2652) pilotato via ioctl. */
    private void toggleChip() {
        if (FmChip.isLive()) {
            FmChip.setEnabled(this, false);
            FmChip.close();
            radio.refreshHardware();
            message("Chip FM", "Collegamento diretto disattivato: l'app resta in DEMO.\n\n"
                    + "Puoi riattivarlo da qui in qualsiasi momento.");
            return;
        }
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Chip FM")
                .setMessage("Collegamento al chip UMW2652 in corso...")
                .setNegativeButton("Chiudi", null)
                .create();
        dlg.show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                FmChip.setEnabled(MainActivity.this, true);
                final boolean ok = FmChip.open(MainActivity.this);
                final String info = FmChip.info();
                final String dev = FmChip.deviceName();
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        dlg.dismiss();
                        radio.refreshHardware();
                        if (ok) {
                            message("Chip FM collegato",
                                    "Driver: " + dev + "\n" + info
                                            + "\n\nSintonizza dal display: la frequenza e' quella reale del chip.");
                        } else {
                            message("Chip FM non collegato",
                                    "Nessun nodo FM accessibile.\n\n"
                                            + "Apri 'Diagnostica hardware' e invia il testo per l'analisi.\n"
                                            + FmChip.probeReport(MainActivity.this));
                        }
                    }
                });
            }
        }).start();
    }

    public void showA11yPanel() {
        boolean on = RadioA11y.isConnected();
        String msg = on
                ? "Servizio accessibilita' ATTIVO.\n\nCon la radio di sistema aperta puoi leggere i suoi controlli (frequenza, pulsanti) e premerli da qui."
                : "Servizio accessibilita' SPENTO.\n\nAttivalo in Impostazioni > Accessibilita' > Radio Auto per comandare i pulsanti della radio di sistema.";
        new AlertDialog.Builder(this)
                .setTitle("Accessibilita' radio")
                .setMessage(msg)
                .setPositiveButton("Impostazioni accessibilita'", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        try {
                            startActivity(new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS));
                        } catch (Exception ignored) {
                        }
                    }
                })
                .setNeutralButton("Controlli radio", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        showA11yDump();
                    }
                })
                .setNegativeButton("Chiudi", null)
                .show();
    }

    private void showA11yDump() {
        final String rep = RadioA11y.dump();
        TextView tv = new TextView(this);
        tv.setText(rep);
        tv.setTextSize(11f);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextIsSelectable(true);
        tv.setPadding(28, 18, 28, 18);
        ScrollView sv = new ScrollView(this);
        sv.addView(tv);
        new AlertDialog.Builder(this)
                .setTitle("Controlli radio di sistema")
                .setView(sv)
                .setPositiveButton("Condividi", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        Intent i = new Intent(Intent.ACTION_SEND);
                        i.setType("text/plain");
                        i.putExtra(Intent.EXTRA_SUBJECT, "Radio Auto - controlli");
                        i.putExtra(Intent.EXTRA_TEXT, rep);
                        try {
                            startActivity(Intent.createChooser(i, "Condividi controlli"));
                        } catch (Exception ignored) {
                        }
                    }
                })
                .setNegativeButton("Chiudi", null)
                .show();
    }

    private void pickRadioApp() {
        final List<Hardware.Target> ts = Hardware.findRadioApps(this);
        if (ts.isEmpty()) {
            message("Radio di sistema",
                    "Nessuna app radio trovata.\n\nEsegui 'Diagnostica hardware' e invia il testo.");
            return;
        }
        String[] names = new String[ts.size()];
        for (int i = 0; i < ts.size(); i++) {
            names[i] = ts.get(i).label + "\n" + ts.get(i).pkg;
        }
        new AlertDialog.Builder(this)
                .setTitle("Radio di sistema")
                .setItems(names, new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        Hardware.select(MainActivity.this, ts.get(which));
                        radio.refreshHardware();
                        message("Collegamento selezionato",
                                ts.get(which).label + "\n" + ts.get(which).pkg
                                        + "\n\nApri la radio di sistema per verificare che si avvii.");
                    }
                })
                .setNegativeButton("Annulla", null)
                .show();
    }

    private void openStock() {
        Hardware.Target t = Hardware.selected(this);
        if (t == null) {
            message("Radio di sistema",
                    "Nessuna radio selezionata.\nUsa 'Scegli la radio di sistema...'.");
            return;
        }
        if (!Hardware.launch(this, t)) {
            message("Radio di sistema", "Impossibile aprire " + t.pkg + ".");
        }
    }

    private void runDiagnostics() {
        final AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Diagnostica hardware")
                .setMessage("Analisi in corso...")
                .setNegativeButton("Chiudi", null)
                .create();
        dlg.show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String rep = Hardware.buildReport(MainActivity.this);
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        dlg.dismiss();
                        showReport(rep);
                    }
                });
            }
        }).start();
    }

    private void showReport(final String rep) {
        TextView tv = new TextView(this);
        tv.setText(rep);
        tv.setTextSize(11f);
        tv.setTypeface(Typeface.MONOSPACE);
        tv.setTextIsSelectable(true);
        tv.setPadding(28, 18, 28, 18);
        ScrollView sv = new ScrollView(this);
        sv.addView(tv);
        new AlertDialog.Builder(this)
                .setTitle("Diagnostica hardware")
                .setView(sv)
                .setPositiveButton("Condividi", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        Intent i = new Intent(Intent.ACTION_SEND);
                        i.setType("text/plain");
                        i.putExtra(Intent.EXTRA_SUBJECT, "Radio Auto - diagnostica");
                        i.putExtra(Intent.EXTRA_TEXT, rep);
                        try {
                            startActivity(Intent.createChooser(i, "Condividi diagnostica"));
                        } catch (Exception ignored) {
                        }
                    }
                })
                .setNegativeButton("Chiudi", null)
                .show();
    }

    private void message(String title, String text) {
        new AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(text)
                .setPositiveButton("OK", null)
                .show();
    }
}

package it.radiosmart.radioauto;

import java.util.Locale;

/**
 * Motore di sintonia.
 *
 * Il sintonizzatore FM/AM reale di questa autoradio (SoC RK3326) e' gestito dal
 * firmware della MCU e non e' esposto da un'API Android pubblica: questa classe
 * produce quindi una simulazione realistica (stazioni, RDS, intensita' di segnale,
 * attenuazione delle interferenze). Per collegare l'hardware e' sufficiente
 * sostituire i metodi contrassegnati con TODO con le chiamate al SDK del
 * produttore: il resto dell'interfaccia utente non va modificato.
 */
public final class Tuner {

    public static final int FM1 = 0;
    public static final int FM2 = 1;
    public static final int FM3 = 2;
    public static final int AM = 3;
    public static final int BANDS = 4;

    public static final String[] BAND_LABELS = {"FM1", "FM2", "FM3", "AM"};

    public static final class Station {
        public final String name;
        public final double freq;
        public final float strength;

        Station(String name, double freq, float strength) {
            this.name = name;
            this.freq = freq;
            this.strength = strength;
        }
    }

    public static final class Preset {
        public String name = "";
        public double freq = 0.0;
        public boolean empty = true;

        public Preset() {
        }

        public Preset(String name, double freq) {
            this.name = name;
            this.freq = freq;
            this.empty = false;
        }
    }

    private static final Station[] FM_STATIONS = {
            new Station("Radio Maria", 87.75, 0.50f),
            new Station("Radio Italia", 88.30, 0.60f),
            new Station("Radio Deejay", 88.90, 0.62f),
            new Station("Radio Capital", 89.50, 0.55f),
            new Station("Radio 105", 90.10, 0.60f),
            new Station("Virgin Radio", 90.70, 0.50f),
            new Station("Radio Kiss Kiss", 91.30, 0.58f),
            new Station("Rai Radio 2", 91.70, 0.66f),
            new Station("m2o", 92.00, 0.55f),
            new Station("Radio Subasio", 92.60, 0.50f),
            new Station("Radio Monte Carlo", 93.20, 0.52f),
            new Station("Rai Radio 3", 94.80, 0.78f),
            new Station("Radiofreccia", 95.40, 0.50f),
            new Station("Radio 24", 96.20, 0.60f),
            new Station("Rai Radio 1", 97.10, 0.95f),
            new Station("Radio Radicale", 98.00, 0.45f),
            new Station("Radio 101", 98.70, 0.55f),
            new Station("Radio Deejay", 99.70, 0.90f),
            new Station("RDS", 100.50, 0.62f),
            new Station("Radio Bruno", 101.20, 0.50f),
            new Station("Radio Sportiva", 102.00, 0.45f),
            new Station("RTL 102.5", 102.50, 0.92f),
            new Station("Radio 105", 103.30, 0.58f),
            new Station("Radio Italia", 104.20, 0.65f),
            new Station("Radio m2o", 105.10, 0.55f),
            new Station("Virgin Radio", 106.70, 0.88f),
            new Station("Radio Maria", 107.50, 0.50f)
    };

    private static final Station[] AM_STATIONS = {
            new Station("Rai Radio 1", 531.0, 0.50f),
            new Station("Rai Radio 2", 657.0, 0.45f),
            new Station("Rai Radio 3", 819.0, 0.42f),
            new Station("Radio Onda", 999.0, 0.40f),
            new Station("Rai Radio 1", 1062.0, 0.38f),
            new Station("Radio Maria", 1251.0, 0.35f),
            new Station("Radio Onda", 1449.0, 0.32f),
            new Station("Rai Radio 2", 1602.0, 0.30f)
    };

    private Tuner() {
    }

    public static Station[] stations(int band) {
        return band == AM ? AM_STATIONS : FM_STATIONS;
    }

    public static double minFreq(int band) {
        return band == AM ? 531.0 : 87.50;
    }

    public static double maxFreq(int band) {
        return band == AM ? 1602.0 : 108.00;
    }

    public static double step(int band) {
        return band == AM ? 9.0 : 0.05;
    }

    public static double clampFreq(int band, double f) {
        if (f < minFreq(band)) f = minFreq(band);
        if (f > maxFreq(band)) f = maxFreq(band);
        double s = step(band);
        return Math.round(f / s) * s;
    }

    public static String formatFreq(int band, double f) {
        if (band == AM) {
            return String.valueOf(Math.round(f));
        }
        return String.format(Locale.US, "%.2f", f);
    }

    /**
     * Intensita' / qualita' del segnale 0..1 alla frequenza indicata.
     * ir: 0 = riduzione interferenze off, 1 bassa, 2 media, 3 alta.
     * Con ir piu' alto la finestra di cattura si allarga (reiezione dei canali
     * adiacenti) e il rumore di fondo si abbassa.
     */
    public static float quality(int band, double f, int ir, boolean dx) {
        float capture = (band == AM ? 12f : 0.22f) * (1f + 0.45f * ir);
        if (dx) {
            capture *= 0.82f;
        }
        float q = 0.05f + 0.03f * (3 - ir);
        for (Station s : stations(band)) {
            float d = (float) Math.abs(f - s.freq) / capture;
            if (d > 2.2f) {
                continue;
            }
            float v = s.strength * Math.max(0f, 1f - d * d * 0.85f);
            if (v > q) {
                q = v;
            }
        }
        if (band == AM) {
            q *= 0.9f;
        }
        return Math.max(0f, Math.min(1f, q));
    }

    /** Stazione piu' vicina alla frequenza, entro la finestra di cattura. */
    public static Station nearest(int band, double f) {
        float capture = band == AM ? 14f : 0.30f;
        Station best = null;
        float bestD = Float.MAX_VALUE;
        for (Station s : stations(band)) {
            float d = (float) Math.abs(f - s.freq);
            if (d < capture && d < bestD) {
                bestD = d;
                best = s;
            }
        }
        return best;
    }

    /** Frequenza della stazione successiva (dir = 1) o precedente (dir = -1). */
    public static double nextStation(int band, double from, int dir, boolean dx) {
        double threshold = dx ? 0.28f : 0.34f;
        double best = -1;
        for (Station s : stations(band)) {
            if (dir > 0 ? s.freq > from + 0.01 : s.freq < from - 0.01) {
                if (s.strength < threshold) {
                    continue;
                }
                if (best < 0 || (dir > 0 ? s.freq < best : s.freq > best)) {
                    best = s.freq;
                }
            }
        }
        if (best < 0) {
            best = dir > 0 ? minFreq(band) : maxFreq(band);
        }
        return clampFreq(band, best);
    }

    public static Preset[][] defaultPresets() {
        Preset[][] p = new Preset[BANDS][6];
        for (int b = 0; b < BANDS; b++) {
            for (int i = 0; i < 6; i++) {
                p[b][i] = new Preset();
            }
        }
        p[FM1][0] = new Preset("Rai Radio 1", 97.10);
        p[FM1][1] = new Preset("Rai Radio 2", 91.70);
        p[FM1][2] = new Preset("Rai Radio 3", 94.80);
        p[FM1][3] = new Preset("Radio Deejay", 99.70);
        p[FM1][4] = new Preset("RTL 102.5", 102.50);
        p[FM1][5] = new Preset("Virgin Radio", 106.70);

        p[FM2][0] = new Preset("Radio Italia", 105.10);
        p[FM2][1] = new Preset("Radio Capital", 89.50);
        p[FM2][2] = new Preset("Radio 105", 90.10);
        p[FM2][3] = new Preset("m2o", 92.00);
        p[FM2][4] = new Preset("Radio 24", 96.20);
        p[FM2][5] = new Preset("Radio Maria", 87.75);

        p[FM3][0] = new Preset("Radio Monte Carlo", 93.20);
        p[FM3][1] = new Preset("Radio Subasio", 92.60);
        p[FM3][2] = new Preset("Radiofreccia", 95.40);
        p[FM3][3] = new Preset("Radio 101", 98.70);
        p[FM3][4] = new Preset("Radio Sportiva", 102.00);
        p[FM3][5] = new Preset("Radio Bruno", 101.20);

        p[AM][0] = new Preset("Rai Radio 1", 999.0);
        p[AM][1] = new Preset("Rai Radio 2", 657.0);
        p[AM][2] = new Preset("Rai Radio 3", 819.0);
        p[AM][3] = new Preset("Radio Onda", 1449.0);
        p[AM][4] = new Preset("Radio Maria", 1251.0);
        p[AM][5] = new Preset("Rai Radio 1", 1062.0);

        return p;
    }
}

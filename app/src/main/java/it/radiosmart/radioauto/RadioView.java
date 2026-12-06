package it.radiosmart.radioauto;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.media.AudioManager;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Interfaccia dell'autoradio su Canvas, stile Material (dark): superfici piatte,
 * pulsanti tonal/outlined, segmented button per le bande, card per i preset.
 * Spazio di progetto 1024x600, scalato per adattarsi.
 */
public class RadioView extends View {

    private static final float DW = 1024f;
    private static final float DH = 600f;

    private static final int OVERLAY_NONE = 0;
    private static final int OVERLAY_SETTINGS = 1;
    private static final int OVERLAY_SEARCH = 2;
    private static final int OVERLAY_FAVS = 3;

    private static final String PREFS = "radio_prefs";
    private static final int SPEC_N = 16;
    private static final String[] IR_LABELS = {"Off", "Bassa", "Media", "Alta"};

    private Context ctx;
    private SharedPreferences prefs;
    private AudioManager am;
    private int streamMax = 15;

    private float scale = 1f;
    private float offX = 0f;
    private float offY = 0f;

    // ---- geometria (spazio di progetto) ----
    private final RectF rHome = new RectF(16f, 8f, 64f, 56f);
    private final RectF rBack = new RectF(960f, 8f, 1008f, 56f);
    private final RectF rBadge = new RectF(176f, 18f, 264f, 46f);
    private final RectF rPrev = new RectF(140f, 162f, 196f, 218f);
    private final RectF rNext = new RectF(828f, 162f, 884f, 218f);
    private final RectF rSeekDown = new RectF(350f, 280f, 470f, 320f);
    private final RectF rSeekUp = new RectF(554f, 280f, 674f, 320f);
    private final RectF rBandGroup = new RectF(324f, 336f, 700f, 380f);
    private final RectF[] rBands = new RectF[4];
    private final RectF[] rPreset = new RectF[7];
    private final RectF rVol = new RectF(60f, 550f, 232f, 578f);
    private final RectF rMute = new RectF(312f, 542f, 416f, 590f);
    private final RectF rSearch = new RectF(436f, 528f, 516f, 600f);
    private final RectF rSpectrum = new RectF(556f, 528f, 636f, 600f);
    private final RectF rSettings = new RectF(664f, 528f, 788f, 600f);
    private final RectF rTheme = new RectF(822f, 528f, 902f, 600f);
    private final RectF rSetPanel = new RectF(212f, 96f, 812f, 508f);
    private final RectF[] rSetRow = new RectF[7];
    private final RectF rSetClose = new RectF(696f, 460f, 800f, 500f);
    private final RectF rListPanel = new RectF(172f, 84f, 852f, 516f);
    private final RectF[] rListRow = new RectF[8];
    private final RectF rListClose = new RectF(696f, 458f, 800f, 496f);

    // ---- stato ----
    private int bandIndex = 0;
    private double freq = 97.10;
    private final double[] lastFreq = {97.10, 102.50, 94.80, 999.0};
    private int themeIndex = 3;
    private int irLevel = 2;
    private boolean seekDx = false;
    private boolean mono = false;
    private boolean rds = true;
    private boolean spectrumOn = true;
    private boolean muted = false;
    private int volume = 65;
    private int preMuteVolume = 65;
    private int overlay = OVERLAY_NONE;
    private Tuner.Preset[][] presets;
    private Hardware.Target hwTarget;
    private final List<Row> rows = new ArrayList<Row>();

    // ---- animazione ----
    private double dispFreq;
    private double animFrom;
    private double animTo;
    private long animStart;
    private long animDur = 320L;
    private long lastFrameMs;
    private float curQuality = 0.9f;
    private final float[] specA = new float[SPEC_N];
    private final float[] specB = new float[SPEC_N];
    private boolean draggingVol = false;
    private long downTime;
    private String toastText = "";
    private long toastUntil = 0L;
    private String clockText = "--:--";
    private long clockStamp = 0L;

    private final SimpleDateFormat clockFmt = new SimpleDateFormat("HH:mm", Locale.getDefault());

    // ---- paint ----
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textP = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Typeface tfBold = Typeface.create("sans-serif", Typeface.BOLD);
    private final Typeface tfMed = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface tfMed2 = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private Shader bgShader;

    private static final class Row {
        String name;
        double freq;
        float quality;
    }

    public RadioView(Context c) {
        super(c);
        init(c);
    }

    public RadioView(Context c, AttributeSet a) {
        super(c, a);
        init(c);
    }

    public RadioView(Context c, AttributeSet a, int defStyle) {
        super(c, a, defStyle);
        init(c);
    }

    private void init(Context c) {
        ctx = c;
        prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        setFocusable(true);
        setKeepScreenOn(true);

        for (int i = 0; i < rBands.length; i++) {
            rBands[i] = new RectF(324f + i * 94f, 336f, 324f + (i + 1) * 94f, 380f);
        }
        for (int i = 0; i < 7; i++) {
            rPreset[i] = new RectF(20f + i * 142f, 396f, 20f + i * 142f + 130f, 520f);
        }
        for (int i = 0; i < rSetRow.length; i++) {
            float y = 156f + i * 44f;
            rSetRow[i] = new RectF(232f, y, 792f, y + 44f);
        }
        for (int i = 0; i < rListRow.length; i++) {
            float y = 152f + i * 38f;
            rListRow[i] = new RectF(200f, y, 824f, y + 36f);
        }

        presets = Tuner.defaultPresets();
        loadPrefs();
        hwTarget = Hardware.selected(c);

        try {
            if (am != null) {
                streamMax = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
                int v = am.getStreamVolume(AudioManager.STREAM_MUSIC);
                volume = Math.round(v * 100f / streamMax);
            }
        } catch (Exception ignored) {
        }

        dispFreq = freq;
        animFrom = freq;
        animTo = freq;
        animStart = SystemClock.uptimeMillis() - animDur;
        lastFrameMs = SystemClock.uptimeMillis();
        buildPaints();
    }

    private void loadPrefs() {
        themeIndex = Math.abs(prefs.getInt("theme", 3)) % Theme.ALL.length;
        if (prefs.getInt("theme_rev", 0) < 1) {
            themeIndex = 3;
            prefs.edit().putInt("theme_rev", 1).putInt("theme", themeIndex).apply();
        }
        irLevel = Math.max(0, Math.min(3, prefs.getInt("ir", 2)));
        bandIndex = Math.max(0, Math.min(Tuner.BANDS - 1, prefs.getInt("band", 0)));
        lastFreq[0] = prefs.getFloat("f0", 97.10f);
        lastFreq[1] = prefs.getFloat("f1", 102.50f);
        lastFreq[2] = prefs.getFloat("f2", 94.80f);
        lastFreq[3] = prefs.getFloat("f3", 999f);
        freq = Tuner.clampFreq(bandIndex, lastFreq[bandIndex]);
        mono = prefs.getBoolean("mono", false);
        rds = prefs.getBoolean("rds", true);
        spectrumOn = prefs.getBoolean("spectrum", true);
        seekDx = prefs.getBoolean("dx", false);

        for (int b = 0; b < Tuner.BANDS; b++) {
            for (int i = 0; i < 6; i++) {
                String s = prefs.getString("p" + b + "_" + i, null);
                if (s == null) {
                    continue;
                }
                int k = s.lastIndexOf('|');
                if (k <= 0) {
                    continue;
                }
                try {
                    presets[b][i] = new Tuner.Preset(s.substring(0, k),
                            Double.parseDouble(s.substring(k + 1)));
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void savePrefs() {
        SharedPreferences.Editor e = prefs.edit();
        e.putInt("theme", themeIndex);
        e.putInt("ir", irLevel);
        e.putInt("band", bandIndex);
        lastFreq[bandIndex] = freq;
        e.putFloat("f0", (float) lastFreq[0]);
        e.putFloat("f1", (float) lastFreq[1]);
        e.putFloat("f2", (float) lastFreq[2]);
        e.putFloat("f3", (float) lastFreq[3]);
        e.putBoolean("mono", mono);
        e.putBoolean("rds", rds);
        e.putBoolean("spectrum", spectrumOn);
        e.putBoolean("dx", seekDx);
        for (int b = 0; b < Tuner.BANDS; b++) {
            for (int i = 0; i < 6; i++) {
                String k = "p" + b + "_" + i;
                if (presets[b][i].empty) {
                    e.remove(k);
                } else {
                    e.putString(k, presets[b][i].name + "|" + presets[b][i].freq);
                }
            }
        }
        e.apply();
    }

    private void buildPaints() {
        Theme th = Theme.ALL[themeIndex];
        bgShader = new LinearGradient(0f, 0f, 0f, DH, th.bgTop, th.bgBottom, Shader.TileMode.CLAMP);
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        scale = Math.min(w / DW, h / DH);
        offX = (w - DW * scale) / 2f;
        offY = (h - DH * scale) / 2f;
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    // ------------------------------------------------------------------
    // Animazione
    // ------------------------------------------------------------------

    private void updateAnim(long now) {
        long el = now - animStart;
        if (el >= animDur || animDur <= 0) {
            dispFreq = animTo;
        } else {
            float k = el / (float) animDur;
            float e = 1f - (1f - k) * (1f - k);
            dispFreq = animFrom + (animTo - animFrom) * e;
        }
        curQuality = Tuner.quality(bandIndex, dispFreq, irLevel, seekDx);

        float dt = Math.min(0.06f, (now - lastFrameMs) / 1000f);
        lastFrameMs = now;
        float target = 0.22f + 0.78f * curQuality;
        float t = now / 1000f;
        for (int i = 0; i < SPEC_N; i++) {
            float w1 = Math.abs((float) (Math.sin(t * 2.1f + i * 0.7f) * Math.cos(t * 1.33f + i * 0.31f)));
            float w2 = Math.abs((float) (Math.sin(t * 1.8f + i * 0.55f) * Math.cos(t * 1.6f + i * 0.39f)));
            float tv1 = spectrumOn ? target * (0.2f + 0.8f * w1) : 0.06f;
            float tv2 = spectrumOn ? target * (0.2f + 0.8f * w2) : 0.06f;
            specA[i] += (tv1 - specA[i]) * Math.min(1f, dt * 8f);
            specB[i] += (tv2 - specB[i]) * Math.min(1f, dt * 8f);
        }
        if (now - clockStamp > 5000L) {
            clockText = clockFmt.format(new Date());
            clockStamp = now;
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        updateAnim(now);
        Theme th = Theme.ALL[themeIndex];

        c.save();
        c.translate(offX, offY);
        c.scale(scale, scale);
        c.clipRect(0f, 0f, DW, DH);

        fill.setStyle(Paint.Style.FILL);
        fill.setShader(bgShader);
        c.drawRect(0f, 0f, DW, DH, fill);
        fill.setShader(null);

        drawHeader(c, th);
        drawStage(c, th);
        drawBands(c, th);
        drawPresets(c, th);
        drawBottomBar(c, th);

        if (now < toastUntil) {
            drawToast(c, th);
        }
        if (overlay == OVERLAY_SETTINGS) {
            drawSettings(c, th);
        } else if (overlay == OVERLAY_SEARCH || overlay == OVERLAY_FAVS) {
            drawList(c, th);
        }

        c.restore();

        if (isShown()) {
            postInvalidateOnAnimation();
        }
    }

    // ------------------------------------------------------------------
    // Testo
    // ------------------------------------------------------------------

    private void txt(Canvas c, String s, float x, float y, float size, int color,
                     boolean bold, Paint.Align align) {
        textP.setTypeface(bold ? tfBold : tfMed);
        textP.setTextSize(size);
        textP.setColor(color);
        textP.setTextAlign(align);
        c.drawText(s, x, y, textP);
    }

    private void txtMedium(Canvas c, String s, float x, float y, float size, int color,
                           Paint.Align align) {
        textP.setTypeface(tfMed2);
        textP.setTextSize(size);
        textP.setColor(color);
        textP.setTextAlign(align);
        c.drawText(s, x, y, textP);
    }

    private void txtFitted(Canvas c, String s, float x, float y, float size, float maxW,
                           int color, boolean bold, Paint.Align align) {
        textP.setTypeface(bold ? tfBold : tfMed);
        textP.setTextSize(size);
        float w = textP.measureText(s);
        if (w > maxW && w > 0f) {
            textP.setTextSize(size * maxW / w);
        }
        textP.setColor(color);
        textP.setTextAlign(align);
        c.drawText(s, x, y, textP);
    }

    // ------------------------------------------------------------------
    // Parti della schermata
    // ------------------------------------------------------------------

    private void drawHeader(Canvas c, Theme th) {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(th.panelFill);
        c.drawRect(0f, 0f, DW, 64f, fill);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1f);
        stroke.setColor(withAlpha(th.panelStroke, 170));
        c.drawLine(0f, 64.5f, DW, 64.5f, stroke);

        drawHome(c, 40f, 32f, 15f, th.text);
        txt(c, "Radio", 80f, 42f, 26f, th.text, true, Paint.Align.LEFT);

        boolean hw = hwTarget != null;
        int badgeColor = hw ? th.accent : 0xFFFFC46B;
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(withAlpha(badgeColor, 30));
        c.drawRoundRect(rBadge, 14f, 14f, fill);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1f);
        stroke.setColor(withAlpha(badgeColor, 160));
        c.drawRoundRect(rBadge, 14f, 14f, stroke);
        txt(c, hw ? "HW" : "DEMO", rBadge.centerX(), 39f, 13f, badgeColor, true, Paint.Align.CENTER);

        drawBars(c, 560f, 42f, curQuality, th.accent, 16f, 5f, 3.5f);
        txt(c, "RDS", 594f, 41f, 15f, rds ? th.text : withAlpha(th.text, 90), true, Paint.Align.LEFT);

        if (irLevel > 0) {
            RectF ir = new RectF(640f, 18f, 688f, 44f);
            fill.setColor(withAlpha(th.accent, 26));
            c.drawRoundRect(ir, 13f, 13f, fill);
            stroke.setColor(withAlpha(th.accent, 130));
            c.drawRoundRect(ir, 13f, 13f, stroke);
            txt(c, "IR" + irLevel, ir.centerX(), 38f, 13f, th.accent, true, Paint.Align.CENTER);
        }

        boolean stereo = !mono && curQuality > 0.52f;
        txt(c, stereo ? "STEREO" : "MONO", 700f, 41f, 14f,
                stereo ? th.text : th.textDim, true, Paint.Align.LEFT);
        txt(c, clockText, 920f, 41f, 22f, th.text, true, Paint.Align.RIGHT);
        drawBack(c, 984f, 32f, 12f, th.text);
    }

    private void drawStage(Canvas c, Theme th) {
        drawSpectrum(c, th);

        Tuner.Station st = Tuner.nearest(bandIndex, dispFreq);
        String name;
        if (rds && st != null && curQuality > 0.34f) {
            name = st.name;
        } else {
            name = "\u2014  \u2014  \u2014";
        }
        textP.setTypeface(tfBold);
        textP.setTextSize(30f);
        float nw = textP.measureText(name);
        if (nw > 560f && nw > 0f) {
            textP.setTextSize(30f * 560f / nw);
        }
        textP.setColor(th.text);
        textP.setTextAlign(Paint.Align.CENTER);
        c.drawText(name, 512f, 124f, textP);

        if (rds) {
            String sub = Tuner.BAND_LABELS[bandIndex] + "  \u00B7  " + "RDS";
            txt(c, sub, 512f, 152f, 14f, th.textDim, false, Paint.Align.CENTER);
        }

        String fs = Tuner.formatFreq(bandIndex, dispFreq);
        textP.setTypeface(tfMed2);
        textP.setTextSize(96f);
        textP.setColor(th.accent);
        textP.setTextAlign(Paint.Align.CENTER);
        float fw = textP.measureText(fs);
        c.drawText(fs, 512f, 250f, textP);
        String unit = bandIndex == Tuner.AM ? "kHz" : "MHz";
        txtMedium(c, unit, 512f + fw / 2f + 10f, 246f, 20f, th.textDim, Paint.Align.LEFT);

        drawRoundButton(c, rPrev, th, 0.9f);
        drawPlay(c, rPrev.centerX(), rPrev.centerY(), 15f, false, th.accent);
        drawRoundButton(c, rNext, th, 0.9f);
        drawPlay(c, rNext.centerX(), rNext.centerY(), 15f, true, th.accent);

        drawPillButton(c, rSeekDown, th, "SEEK-");
        drawPillButton(c, rSeekUp, th, "SEEK+");
    }

    private void drawSpectrum(Canvas c, Theme th) {
        float baseY = 246f;
        float bw = 4.5f;
        float gap = 3f;
        fill.setStyle(Paint.Style.FILL);
        for (int i = 0; i < SPEC_N; i++) {
            float h = 4f + specA[i] * 58f;
            float x = 200f + i * (bw + gap);
            fill.setColor(withAlpha(th.accent, (int) (20 + 55 * specA[i])));
            c.drawRoundRect(new RectF(x, baseY - h, x + bw, baseY), 2f, 2f, fill);
        }
        for (int i = 0; i < SPEC_N; i++) {
            float h = 4f + specB[i] * 58f;
            float x = 704f + i * (bw + gap);
            fill.setColor(withAlpha(th.accent, (int) (20 + 55 * specB[i])));
            c.drawRoundRect(new RectF(x, baseY - h, x + bw, baseY), 2f, 2f, fill);
        }
    }

    private void drawBands(Canvas c, Theme th) {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(withAlpha(th.panelFill, 200));
        c.drawRoundRect(rBandGroup, 22f, 22f, fill);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1f);
        stroke.setColor(withAlpha(th.panelStroke, 170));
        c.drawRoundRect(rBandGroup, 22f, 22f, stroke);

        for (int i = 0; i < rBands.length; i++) {
            RectF r = new RectF(rBands[i]);
            r.inset(3f, 3f);
            boolean sel = i == bandIndex;
            if (sel) {
                fill.setColor(th.accent);
                c.drawRoundRect(r, 19f, 19f, fill);
            }
            txt(c, Tuner.BAND_LABELS[i], r.centerX(), r.centerY() + 5f, 14f,
                    sel ? th.bgBottom : th.text, true, Paint.Align.CENTER);
        }
    }

    private void drawPresets(Canvas c, Theme th) {
        for (int i = 0; i < rPreset.length; i++) {
            RectF r = rPreset[i];
            boolean filled = i < 6 && !presets[bandIndex][i].empty;
            boolean playing = filled && Math.abs(presets[bandIndex][i].freq - freq) < 0.03;

            fill.setStyle(Paint.Style.FILL);
            stroke.setStyle(Paint.Style.STROKE);
            if (playing) {
                fill.setColor(withAlpha(th.accent2, 150));
                c.drawRoundRect(r, 16f, 16f, fill);
                stroke.setStrokeWidth(2f);
                stroke.setColor(th.accent);
                c.drawRoundRect(r, 16f, 16f, stroke);
            } else {
                fill.setColor(th.panelFill);
                c.drawRoundRect(r, 16f, 16f, fill);
                stroke.setStrokeWidth(1f);
                stroke.setColor(withAlpha(th.panelStroke, 150));
                c.drawRoundRect(r, 16f, 16f, stroke);
            }

            if (i < 6) {
                txt(c, String.valueOf(i + 1), r.left + 14f, r.top + 26f, 12f,
                        playing ? th.accent : th.textDim, true, Paint.Align.LEFT);
                Tuner.Preset p = presets[bandIndex][i];
                String nm = p.empty ? "\u2014 vuoto \u2014" : p.name;
                txtFitted(c, nm, r.left + 14f, r.top + 60f, 15f, r.width() - 28f,
                        th.text, true, Paint.Align.LEFT);
                if (!p.empty) {
                    txt(c, Tuner.formatFreq(bandIndex, p.freq),
                            r.left + 14f, r.top + 88f, 13f, th.textDim, false, Paint.Align.LEFT);
                }
                if (playing) {
                    drawBars(c, r.right - 34f, r.top + 94f, curQuality, th.accent, 12f, 3f, 2.5f);
                }
            } else {
                drawStar(c, r.centerX(), r.top + 58f, 18f, th.accent);
                txt(c, "Preferiti", r.centerX(), r.top + 98f, 14f, th.text, true, Paint.Align.CENTER);
            }
        }
    }

    private void drawBottomBar(Canvas c, Theme th) {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(th.panelFill);
        c.drawRect(0f, 528f, DW, DH, fill);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1f);
        stroke.setColor(withAlpha(th.panelStroke, 170));
        c.drawLine(0f, 528.5f, DW, 528.5f, stroke);

        drawSpeaker(c, 30f, 564f, 12f, th.text, false);
        float sy = 564f;
        float tx = 60f + 172f * volume / 100f;
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(withAlpha(th.textDim, 60));
        c.drawRoundRect(new RectF(60f, sy - 3f, 232f, sy + 3f), 3f, 3f, fill);
        if (tx > 61f) {
            fill.setColor(th.accent);
            c.drawRoundRect(new RectF(60f, sy - 3f, tx, sy + 3f), 3f, 3f, fill);
        }
        fill.setColor(th.accent);
        c.drawCircle(tx, sy, 9f, fill);
        fill.setColor(th.panelFill);
        c.drawCircle(tx, sy, 4f, fill);

        txt(c, volume + "%", 248f, 570f, 18f, th.text, true, Paint.Align.LEFT);

        fill.setColor(muted ? withAlpha(th.accent, 55) : withAlpha(th.accent, 26));
        c.drawRoundRect(rMute, 14f, 14f, fill);
        stroke.setStrokeWidth(1f);
        stroke.setColor(withAlpha(th.accent, muted ? 150 : 90));
        c.drawRoundRect(rMute, 14f, 14f, stroke);
        drawSpeaker(c, rMute.left + 24f, 560f, 9f, muted ? th.accent : th.text, muted);
        txt(c, "Muto", rMute.left + 44f, 566f, 13f, muted ? th.accent : th.text, true, Paint.Align.LEFT);

        drawSearch(c, rSearch.centerX(), 552f, 10f, th.textDim);
        txt(c, "Ricerca", rSearch.centerX(), 590f, 11f, th.textDim, false, Paint.Align.CENTER);

        drawBarsIcon(c, rSpectrum.centerX(), 552f, 10f, spectrumOn ? th.accent : th.textDim);
        txt(c, "Spettro", rSpectrum.centerX(), 590f, 11f,
                spectrumOn ? th.accent : th.textDim, false, Paint.Align.CENTER);

        drawGear(c, rSettings.centerX(), 552f, 10f, th.textDim);
        txtFitted(c, "Impostazioni", rSettings.centerX(), 590f, 11f, 120f,
                th.textDim, false, Paint.Align.CENTER);

        drawPalette(c, rTheme.centerX(), 552f, 10f, th);
        txt(c, "Tema", rTheme.centerX(), 590f, 11f, th.textDim, false, Paint.Align.CENTER);
    }

    private void drawToast(Canvas c, Theme th) {
        textP.setTypeface(tfMed);
        textP.setTextSize(14f);
        float w = textP.measureText(toastText) + 40f;
        RectF r = new RectF(512f - w / 2f, 448f, 512f + w / 2f, 488f);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(th.panelFill);
        c.drawRoundRect(r, 10f, 10f, fill);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1f);
        stroke.setColor(withAlpha(th.panelStroke, 160));
        c.drawRoundRect(r, 10f, 10f, stroke);
        txt(c, toastText, 512f, 473f, 14f, th.text, false, Paint.Align.CENTER);
    }

    private void drawSettings(Canvas c, Theme th) {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0x99000000);
        c.drawRect(0f, 0f, DW, DH, fill);
        fill.setColor(th.panelFill);
        c.drawRoundRect(rSetPanel, 28f, 28f, fill);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1f);
        stroke.setColor(withAlpha(th.panelStroke, 170));
        c.drawRoundRect(rSetPanel, 28f, 28f, stroke);

        txt(c, "Impostazioni", 244f, 140f, 20f, th.text, true, Paint.Align.LEFT);

        String[] labels = {"Riduzione interferenze", "Sensibilita' ricerca", "Stereo", "RDS",
                "Spettro", "Hardware radio", "Radio di sistema"};
        String[] values = {IR_LABELS[irLevel], seekDx ? "DX" : "Locale", mono ? "Mono" : "Auto",
                rds ? "Attivo" : "Spento", spectrumOn ? "Attivo" : "Spento",
                hwTarget != null ? "collegata" : "demo", ""};

        for (int i = 0; i < labels.length; i++) {
            RectF row = rSetRow[i];
            txt(c, labels[i], row.left + 12f, row.bottom - 14f, 15f, th.text, false, Paint.Align.LEFT);
            if (i < 6) {
                txt(c, values[i], 780f, row.bottom - 14f, 15f, th.accent, true, Paint.Align.RIGHT);
            } else {
                txt(c, "Apri  \u203A", 780f, row.bottom - 14f, 15f, th.accent, true, Paint.Align.RIGHT);
            }
        }

        txt(c, "Chiudi", 800f, 492f, 15f, th.accent, true, Paint.Align.RIGHT);
    }

    private void drawList(Canvas c, Theme th) {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0x99000000);
        c.drawRect(0f, 0f, DW, DH, fill);
        fill.setColor(th.panelFill);
        c.drawRoundRect(rListPanel, 28f, 28f, fill);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1f);
        stroke.setColor(withAlpha(th.panelStroke, 170));
        c.drawRoundRect(rListPanel, 28f, 28f, stroke);

        String title = overlay == OVERLAY_FAVS ? "Preferiti" : "Ricerca stazioni";
        txt(c, title, 204f, 128f, 20f, th.text, true, Paint.Align.LEFT);
        txt(c, Tuner.BAND_LABELS[bandIndex], 820f, 128f, 13f, th.textDim, false, Paint.Align.RIGHT);

        for (int i = 0; i < rows.size() && i < rListRow.length; i++) {
            Row row = rows.get(i);
            boolean cur = Math.abs(row.freq - freq) < 0.03;
            RectF rr = rListRow[i];
            if (cur) {
                fill.setColor(withAlpha(th.accent, 26));
                c.drawRoundRect(rr, 10f, 10f, fill);
            }
            txt(c, Tuner.formatFreq(bandIndex, row.freq), rr.left + 10f, rr.centerY() + 5f, 14f,
                    cur ? th.accent : th.textDim, true, Paint.Align.LEFT);
            txtFitted(c, row.name, rr.left + 96f, rr.centerY() + 5f, 14f, 440f,
                    th.text, false, Paint.Align.LEFT);
            drawBars(c, rr.right - 60f, rr.centerY() + 6f, row.quality, th.accent, 14f, 4f, 3f);
        }

        txt(c, "Chiudi", 800f, 488f, 15f, th.accent, true, Paint.Align.RIGHT);
    }

    // ------------------------------------------------------------------
    // Icone
    // ------------------------------------------------------------------

    private void drawBars(Canvas c, float x, float baseline, float q, int color,
                          float maxH, float bw, float gap) {
        fill.setStyle(Paint.Style.FILL);
        for (int i = 0; i < 4; i++) {
            float h = maxH * (0.3f + 0.233f * i);
            boolean on = q > 0.16f + i * 0.2f;
            float bx = x + i * (bw + gap);
            fill.setColor(on ? color : withAlpha(color, 55));
            c.drawRoundRect(new RectF(bx, baseline - h, bx + bw, baseline), 1.5f, 1.5f, fill);
        }
    }

    private void drawRoundButton(Canvas c, RectF r, Theme th, float strength) {
        float cx = r.centerX();
        float cy = r.centerY();
        float rad = r.width() / 2f;
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(withAlpha(th.accent, (int) (22 * strength)));
        c.drawCircle(cx, cy, rad, fill);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.2f);
        stroke.setColor(withAlpha(th.accent, (int) (120 * strength)));
        c.drawCircle(cx, cy, rad - 0.6f, stroke);
    }

    private void drawPillButton(Canvas c, RectF r, Theme th, String label) {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(withAlpha(th.accent, 14));
        c.drawRoundRect(r, 20f, 20f, fill);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.2f);
        stroke.setColor(withAlpha(th.accent, 110));
        c.drawRoundRect(r, 20f, 20f, stroke);
        txt(c, label, r.centerX(), r.centerY() + 5f, 14f, th.accent, true, Paint.Align.CENTER);
    }

    private void drawPlay(Canvas c, float cx, float cy, float s, boolean right, int color) {
        Path p = new Path();
        if (right) {
            p.moveTo(cx - s * 0.55f, cy - s * 0.9f);
            p.lineTo(cx + s * 0.8f, cy);
            p.lineTo(cx - s * 0.55f, cy + s * 0.9f);
        } else {
            p.moveTo(cx + s * 0.55f, cy - s * 0.9f);
            p.lineTo(cx - s * 0.8f, cy);
            p.lineTo(cx + s * 0.55f, cy + s * 0.9f);
        }
        p.close();
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(color);
        c.drawPath(p, fill);
    }

    private void drawHome(Canvas c, float cx, float cy, float s, int color) {
        Path p = new Path();
        p.moveTo(cx, cy - s);
        p.lineTo(cx + s, cy - s * 0.05f);
        p.lineTo(cx + s * 0.72f, cy - s * 0.05f);
        p.lineTo(cx + s * 0.72f, cy + s * 0.9f);
        p.lineTo(cx - s * 0.72f, cy + s * 0.9f);
        p.lineTo(cx - s * 0.72f, cy - s * 0.05f);
        p.lineTo(cx - s, cy - s * 0.05f);
        p.close();
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(color);
        c.drawPath(p, fill);
    }

    private void drawBack(Canvas c, float cx, float cy, float s, int color) {
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(2.4f);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        stroke.setColor(color);
        Path p = new Path();
        p.moveTo(cx + s * 0.55f, cy - s * 0.65f);
        p.lineTo(cx - s * 0.25f, cy);
        p.lineTo(cx + s * 0.55f, cy + s * 0.65f);
        c.drawPath(p, stroke);
        c.drawLine(cx - s * 0.25f, cy, cx + s * 0.6f, cy, stroke);
        stroke.setStrokeCap(Paint.Cap.BUTT);
    }

    private void drawSpeaker(Canvas c, float cx, float cy, float s, int color, boolean isMuted) {
        Path p = new Path();
        p.moveTo(cx - s * 0.95f, cy - s * 0.34f);
        p.lineTo(cx - s * 0.5f, cy - s * 0.34f);
        p.lineTo(cx + s * 0.02f, cy - s * 0.9f);
        p.lineTo(cx + s * 0.02f, cy + s * 0.9f);
        p.lineTo(cx - s * 0.5f, cy + s * 0.34f);
        p.lineTo(cx - s * 0.95f, cy + s * 0.34f);
        p.close();
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(color);
        c.drawPath(p, fill);

        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(1.8f);
        stroke.setColor(color);
        stroke.setStrokeCap(Paint.Cap.ROUND);
        if (isMuted) {
            c.drawLine(cx + s * 0.35f, cy - s * 0.35f, cx + s * 1.0f, cy + s * 0.35f, stroke);
            c.drawLine(cx + s * 1.0f, cy - s * 0.35f, cx + s * 0.35f, cy + s * 0.35f, stroke);
        } else {
            c.drawArc(new RectF(cx - s * 0.1f, cy - s * 0.6f, cx + s * 0.85f, cy + s * 0.6f),
                    -60f, 120f, false, stroke);
        }
        stroke.setStrokeCap(Paint.Cap.BUTT);
    }

    private void drawSearch(Canvas c, float cx, float cy, float r, int color) {
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(2f);
        stroke.setColor(color);
        c.drawCircle(cx - r * 0.15f, cy - r * 0.15f, r * 0.62f, stroke);
        c.drawLine(cx + r * 0.32f, cy + r * 0.32f, cx + r * 0.95f, cy + r * 0.95f, stroke);
    }

    private void drawBarsIcon(Canvas c, float cx, float cy, float r, int color) {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(color);
        for (int i = 0; i < 4; i++) {
            float h = r * (0.45f + 0.55f * ((i + 1) / 4f));
            float x = cx - r * 0.9f + i * (r * 0.5f);
            c.drawRoundRect(new RectF(x, cy + r * 0.8f - h, x + r * 0.28f, cy + r * 0.8f),
                    1.5f, 1.5f, fill);
        }
    }

    private void drawGear(Canvas c, float cx, float cy, float r, int color) {
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(2f);
        stroke.setColor(color);
        c.drawCircle(cx, cy, r * 0.55f, stroke);
        for (int i = 0; i < 8; i++) {
            double a = Math.toRadians(i * 45.0);
            float x1 = cx + (float) Math.cos(a) * r * 0.8f;
            float y1 = cy + (float) Math.sin(a) * r * 0.8f;
            float x2 = cx + (float) Math.cos(a) * r * 1.05f;
            float y2 = cy + (float) Math.sin(a) * r * 1.05f;
            c.drawLine(x1, y1, x2, y2, stroke);
        }
    }

    private void drawStar(Canvas c, float cx, float cy, float r, int color) {
        Path p = new Path();
        for (int i = 0; i < 10; i++) {
            double a = Math.toRadians(-90.0 + i * 36.0);
            float rr = (i % 2 == 0) ? r : r * 0.45f;
            float x = cx + (float) Math.cos(a) * rr;
            float y = cy + (float) Math.sin(a) * rr;
            if (i == 0) {
                p.moveTo(x, y);
            } else {
                p.lineTo(x, y);
            }
        }
        p.close();
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(color);
        c.drawPath(p, fill);
    }

    private void drawPalette(Canvas c, float cx, float cy, float r, Theme th) {
        RectF o = new RectF(cx - r, cy - r, cx + r, cy + r);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(th.accent);
        c.drawArc(o, 200f, 120f, true, fill);
        fill.setColor(0xFFFFC46B);
        c.drawArc(o, 320f, 120f, true, fill);
        fill.setColor(0xFF7BDBA0);
        c.drawArc(o, 80f, 120f, true, fill);
        fill.setColor(th.panelFill);
        c.drawCircle(cx, cy, r * 0.34f, fill);
    }

    // ------------------------------------------------------------------
    // Tocchi
    // ------------------------------------------------------------------

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        float x = (e.getX() - offX) / scale;
        float y = (e.getY() - offY) / scale;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downTime = SystemClock.uptimeMillis();
                draggingVol = overlay == OVERLAY_NONE && rVol.contains(x, y);
                if (draggingVol) {
                    setVolumeFromX(x);
                }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (draggingVol) {
                    setVolumeFromX(x);
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (draggingVol) {
                    draggingVol = false;
                    savePrefs();
                    return true;
                }
                tap(x, y, SystemClock.uptimeMillis() - downTime > 600L);
                return true;
            case MotionEvent.ACTION_CANCEL:
                draggingVol = false;
                return true;
            default:
                return super.onTouchEvent(e);
        }
    }

    private void tap(float x, float y, boolean longPress) {
        if (overlay == OVERLAY_SETTINGS) {
            for (int i = 0; i < rSetRow.length; i++) {
                if (rSetRow[i].contains(x, y)) {
                    if (i < 5) {
                        cycleSetting(i);
                    } else if (i == 5) {
                        openHardware();
                    } else {
                        openStockRadio();
                    }
                    return;
                }
            }
            if (rSetClose.contains(x, y) || !rSetPanel.contains(x, y)) {
                overlay = OVERLAY_NONE;
                savePrefs();
                invalidate();
            }
            return;
        }
        if (overlay == OVERLAY_SEARCH || overlay == OVERLAY_FAVS) {
            for (int i = 0; i < rows.size() && i < rListRow.length; i++) {
                if (rListRow[i].contains(x, y)) {
                    tuneTo(rows.get(i).freq, 320L);
                    overlay = OVERLAY_NONE;
                    savePrefs();
                    return;
                }
            }
            if (rListClose.contains(x, y) || !rListPanel.contains(x, y)) {
                overlay = OVERLAY_NONE;
                invalidate();
            }
            return;
        }

        if (rHome.contains(x, y)) {
            goHome();
            return;
        }
        if (rBack.contains(x, y)) {
            if (ctx instanceof Activity) {
                ((Activity) ctx).finish();
            }
            return;
        }
        if (rPrev.contains(x, y)) {
            step(-1);
            return;
        }
        if (rNext.contains(x, y)) {
            step(1);
            return;
        }
        if (rSeekDown.contains(x, y)) {
            seek(-1);
            return;
        }
        if (rSeekUp.contains(x, y)) {
            seek(1);
            return;
        }
        for (int i = 0; i < rBands.length; i++) {
            if (rBands[i].contains(x, y)) {
                setBand(i);
                return;
            }
        }
        for (int i = 0; i < rPreset.length; i++) {
            if (rPreset[i].contains(x, y)) {
                if (i == 6) {
                    openFavs();
                    return;
                }
                if (longPress) {
                    storePreset(i);
                    return;
                }
                Tuner.Preset p = presets[bandIndex][i];
                if (p.empty) {
                    storePreset(i);
                } else {
                    tuneTo(p.freq, 280L);
                }
                return;
            }
        }
        if (rMute.contains(x, y)) {
            toggleMute();
            return;
        }
        if (rSearch.contains(x, y)) {
            openSearch();
            return;
        }
        if (rSpectrum.contains(x, y)) {
            spectrumOn = !spectrumOn;
            savePrefs();
            invalidate();
            return;
        }
        if (rSettings.contains(x, y)) {
            overlay = OVERLAY_SETTINGS;
            invalidate();
            return;
        }
        if (rTheme.contains(x, y)) {
            themeIndex = (themeIndex + 1) % Theme.ALL.length;
            buildPaints();
            savePrefs();
            invalidate();
        }
    }

    private void cycleSetting(int i) {
        if (i == 0) {
            irLevel = (irLevel + 1) % 4;
        } else if (i == 1) {
            seekDx = !seekDx;
        } else if (i == 2) {
            mono = !mono;
        } else if (i == 3) {
            rds = !rds;
        } else {
            spectrumOn = !spectrumOn;
        }
        savePrefs();
        invalidate();
    }

    // ------------------------------------------------------------------
    // Logica di sintonia
    // ------------------------------------------------------------------

    private void tuneTo(double f, long ms) {
        f = Tuner.clampFreq(bandIndex, f);
        animFrom = dispFreq;
        animTo = f;
        freq = f;
        animDur = ms;
        animStart = SystemClock.uptimeMillis();
        if (hwTarget != null) {
            Hardware.sendTune(ctx, hwTarget, bandIndex, freq);
        }
        invalidate();
    }

    private void seek(int dir) {
        double target = Tuner.nextStation(bandIndex, freq, dir, seekDx);
        tuneTo(target, 700L);
    }

    private void step(int dir) {
        double target = Tuner.nextStation(bandIndex, freq, dir, seekDx);
        tuneTo(target, 240L);
    }

    private void setBand(int b) {
        if (b == bandIndex) {
            return;
        }
        lastFreq[bandIndex] = freq;
        bandIndex = b;
        double target = lastFreq[bandIndex];
        freq = Tuner.clampFreq(bandIndex, target);
        dispFreq = freq;
        animFrom = freq;
        animTo = freq;
        animStart = SystemClock.uptimeMillis() - animDur;
        savePrefs();
        invalidate();
    }

    private void storePreset(int i) {
        Tuner.Station st = Tuner.nearest(bandIndex, freq);
        String name = st != null ? st.name : "Memoria " + (i + 1);
        presets[bandIndex][i] = new Tuner.Preset(name, freq);
        showToast("Memoria " + (i + 1) + " salvata");
        savePrefs();
    }

    private void showToast(String s) {
        toastText = s;
        toastUntil = SystemClock.uptimeMillis() + 2200L;
        invalidate();
    }

    private void openSearch() {
        rows.clear();
        for (Tuner.Station s : Tuner.stations(bandIndex)) {
            Row r = new Row();
            r.name = s.name;
            r.freq = s.freq;
            r.quality = Tuner.quality(bandIndex, s.freq, irLevel, seekDx);
            rows.add(r);
        }
        overlay = OVERLAY_SEARCH;
        invalidate();
    }

    private void openFavs() {
        rows.clear();
        for (int i = 0; i < 6; i++) {
            Tuner.Preset p = presets[bandIndex][i];
            if (p.empty) {
                continue;
            }
            Row r = new Row();
            r.name = (i + 1) + "  " + p.name;
            r.freq = p.freq;
            r.quality = Tuner.quality(bandIndex, p.freq, irLevel, seekDx);
            rows.add(r);
        }
        overlay = OVERLAY_FAVS;
        invalidate();
    }

    private void goHome() {
        Intent i = new Intent(Intent.ACTION_MAIN);
        i.addCategory(Intent.CATEGORY_HOME);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(i);
        } catch (Exception ignored) {
        }
    }

    public void refreshHardware() {
        hwTarget = Hardware.selected(ctx);
        invalidate();
    }

    private void openHardware() {
        if (ctx instanceof MainActivity) {
            ((MainActivity) ctx).showHardwarePanel();
        }
        hwTarget = Hardware.selected(ctx);
        invalidate();
    }

    private void openStockRadio() {
        hwTarget = Hardware.selected(ctx);
        if (hwTarget == null) {
            if (ctx instanceof MainActivity) {
                ((MainActivity) ctx).showHardwarePanel();
            }
            return;
        }
        if (!Hardware.launch(ctx, hwTarget)) {
            showToast("Radio di sistema non disponibile");
        }
    }

    // ------------------------------------------------------------------
    // Volume
    // ------------------------------------------------------------------

    private void setVolumeFromX(float x) {
        float k = (x - 60f) / 172f;
        k = Math.max(0f, Math.min(1f, k));
        volume = Math.round(k * 100f);
        muted = volume == 0;
        applyVolume();
        invalidate();
    }

    private void applyVolume() {
        int v = muted ? 0 : volume;
        try {
            if (am != null && streamMax > 0) {
                int idx = Math.round(v * streamMax / 100f);
                am.setStreamVolume(AudioManager.STREAM_MUSIC,
                        Math.max(0, Math.min(streamMax, idx)), 0);
            }
        } catch (Exception ignored) {
        }
    }

    private void toggleMute() {
        if (!muted) {
            preMuteVolume = volume;
            muted = true;
        } else {
            muted = false;
            volume = preMuteVolume > 0 ? preMuteVolume : 40;
        }
        applyVolume();
        savePrefs();
        invalidate();
    }

    public void nudgeVolume(int delta) {
        volume = Math.max(0, Math.min(100, volume + delta));
        muted = volume == 0;
        if (!muted) {
            preMuteVolume = volume;
        }
        applyVolume();
        invalidate();
    }
}

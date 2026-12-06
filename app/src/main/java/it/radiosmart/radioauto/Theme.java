package it.radiosmart.radioauto;

/** Palette Material (dark) selezionabili con il tasto "Tema". */
public final class Theme {

    public final String name;
    public final int bgTop;
    public final int bgBottom;
    public final int accent;
    public final int accent2;
    public final int text;
    public final int textDim;
    public final int panelFill;
    public final int panelStroke;

    private Theme(String name, int bgTop, int bgBottom, int accent, int accent2,
                  int text, int textDim, int panelFill, int panelStroke) {
        this.name = name;
        this.bgTop = bgTop;
        this.bgBottom = bgBottom;
        this.accent = accent;
        this.accent2 = accent2;
        this.text = text;
        this.textDim = textDim;
        this.panelFill = panelFill;
        this.panelStroke = panelStroke;
    }

    public static final Theme[] ALL = new Theme[]{
            new Theme("Blu", 0xFF0D1417, 0xFF070B0C, 0xFF7CC8FF, 0xFF0B4A6F,
                    0xFFE3EDF3, 0xFFAEC3CF, 0xFF131E24, 0xFF3A5A6B),
            new Theme("Ambra", 0xFF1A1408, 0xFF0B0904, 0xFFFFC46B, 0xFF7A4E00,
                    0xFFF4EADB, 0xFFD6C2A4, 0xFF241B10, 0xFF6B5537),
            new Theme("Verde", 0xFF0C1710, 0xFF050B07, 0xFF7BDBA0, 0xFF11603A,
                    0xFFE4F3E9, 0xFFADC9BA, 0xFF122019, 0xFF3C6350),
            new Theme("Rosso", 0xFF1A1110, 0xFF0E0B0A, 0xFFFF6B6B, 0xFF8C1D18,
                    0xFFF3E7E4, 0xFFCBB4B0, 0xFF231817, 0xFF5D403E),
            new Theme("Viola", 0xFF161021, 0xFF0A0610, 0xFFC8A6FF, 0xFF5A2D91,
                    0xFFEFE8F8, 0xFFC4B6D6, 0xFF1E1730, 0xFF574470),
            new Theme("Ciano", 0xFF081719, 0xFF040A0B, 0xFF6EE7E0, 0xFF146C6B,
                    0xFFE4F6F5, 0xFFAECDCB, 0xFF102022, 0xFF3F6363)
    };
}

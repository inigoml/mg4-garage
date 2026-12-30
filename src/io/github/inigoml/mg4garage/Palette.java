package io.github.inigoml.mg4garage;

/** The colours of one theme. */
final class Palette {
    static final Palette DARK = new Palette(0xFF0D1015, 0xFF1B2028, 0xFF2A303A, 0xFFF2F4F6, 0xFF12161C,
            0xFF9AA4B2, 0xFF4ADE80, 0xFFFB923C, 0xFFFBBF24, 0xFFA5D6A7, 0xFFFFAB91,
            0xFF596273, 0xFFD5DAE1, 0xFFFBBF24, 0x55FFFFFF);
    static final Palette LIGHT = new Palette(0xFFEEF1F5, 0xFFFFFFFF, 0xFFDFE4EC, 0xFF12161C, 0xFFFFFFFF,
            0xFF525C6B, 0xFF15803D, 0xFFC2410C, 0xFFB45309, 0xFF166534, 0xFFB91C1C,
            0xFF8A94A6, 0xFF64748B, 0xFFF59E0B, 0x22000000);

    final int background, card, neutral;
    /** Main text, also the background of the highlighted button, and the text on that one. */
    final int text, onText;
    /** Secondary text. */
    final int muted;
    /** Open and Close arrows, and the state words. */
    final int green, orange, amber;
    final int okText, errorText;
    /** The drawing of a door: its frame, its slats when closed and when not. */
    final int frame, slatClosed, slatMoving;
    final int ripple;

    private Palette(int background, int card, int neutral, int text, int onText, int muted, int green,
            int orange, int amber, int okText, int errorText, int frame, int slatClosed, int slatMoving,
            int ripple) {
        this.background = background;
        this.card = card;
        this.neutral = neutral;
        this.text = text;
        this.onText = onText;
        this.muted = muted;
        this.green = green;
        this.orange = orange;
        this.amber = amber;
        this.okText = okText;
        this.errorText = errorText;
        this.frame = frame;
        this.slatClosed = slatClosed;
        this.slatMoving = slatMoving;
        this.ripple = ripple;
    }
}

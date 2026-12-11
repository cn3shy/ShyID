package com.shyid.dock;

/**
 * Renders the static footer badge. 220×28, Shine dot mark + 「ShyID 已停靠」 +
 * 「No.SHY-XXXXXXXX」. The dock number is validated by DockService before it
 * reaches this template (SHY- + 8 chars of A–Z2–7), so no further escaping.
 */
final class BadgeSvg {

    private BadgeSvg() {
    }

    static String render(String dockNo, boolean dark) {
        String frame = dark ? "#2c1b24" : "#fff8fa";
        String border = dark ? "#5a4650" : "#edd3dc";
        String text = dark ? "#fff4f6" : "#2c1b24";
        String muted = dark ? "#c9a2b0" : "#6d5a62";
        String beacon = "#d9557e";
        return """
                <svg xmlns="http://www.w3.org/2000/svg" width="220" height="28" \
                viewBox="0 0 220 28" role="img" aria-label="ShyID 已停靠 No.%s">
                  <rect x="0.5" y="0.5" width="219" height="27" rx="3" fill="%s" stroke="%s"/>
                  <circle cx="16" cy="14" r="4.5" fill="%s"/>
                  <circle cx="16" cy="14" r="7.5" fill="none" stroke="%s" stroke-opacity="0.45"/>
                  <text x="30" y="13" font-family="'Noto Sans SC','PingFang SC',sans-serif" \
                font-size="11" font-weight="600" fill="%s">ShyID 已停靠</text>
                  <text x="30" y="23.5" font-family="'Noto Sans Mono',monospace" \
                font-size="8.5" fill="%s">No.%s</text>
                </svg>
                """.formatted(dockNo, frame, border, beacon, beacon, text, muted, dockNo);
    }
}

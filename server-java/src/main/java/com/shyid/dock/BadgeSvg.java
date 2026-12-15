package com.shyid.dock;

/**
 * Renders the static footer badge. 248×36, a vector magic wand with sparkles +
 * 「ShyID已停靠」 + the SHY-XXXXXXXX dock number. The dock number is validated
 * by DockService before it reaches this template (SHY- + 8 chars of A–Z2–7),
 * so no further escaping is needed.
 */
final class BadgeSvg {

    private static final int WIDTH = 248;
    private static final int HEIGHT = 36;

    private BadgeSvg() {
    }

    static String render(String dockNo, boolean dark) {
        String frame = dark ? "#191417" : "#fffdfb";
        String border = dark ? "#40373b" : "#e8e2dc";
        String text = dark ? "#fffafc" : "#191417";
        String codeBackground = dark ? "#2b2327" : "#f5f0f2";
        String codeText = dark ? "#ffdbe4" : "#8d3855";
        String wand = "#e35d76";
        String sparkle = dark ? "#ffd28a" : "#dd9b3d";
        return """
                <svg xmlns="http://www.w3.org/2000/svg" width="%d" height="%d" \
                viewBox="0 0 %d %d" role="img" aria-label="ShyID已停靠 %s">
                  <rect x="0.5" y="0.5" width="%d" height="%d" rx="17.5" \
                fill="%s" stroke="%s"/>
                  <g id="magic-wand" transform="translate(11 6)" fill="none" \
                stroke-linecap="round" stroke-linejoin="round">
                    <path d="M3.5 20.5 17 7" stroke="%s" stroke-width="2.4"/>
                    <path d="m17.8 2.2 1.35 3.15L22.3 6.7l-3.15 1.35-1.35 3.15-1.35-3.15L13.3 6.7l3.15-1.35Z" \
                fill="%s" stroke="none"/>
                    <path d="M6.2 4.2v3M4.7 5.7h3M21.2 14.1v2.8M19.8 15.5H23" \
                stroke="%s" stroke-width="1.4"/>
                  </g>
                  <text x="43" y="22.5" font-family="'Noto Sans SC','PingFang SC','Microsoft YaHei',sans-serif" \
                font-size="12.5" font-weight="600" fill="%s">ShyID已停靠</text>
                  <rect x="124" y="8" width="112" height="20" rx="10" fill="%s"/>
                  <text x="180" y="21.8" text-anchor="middle" \
                font-family="'Noto Sans Mono','Cascadia Mono',ui-monospace,monospace" \
                font-size="10.5" font-weight="600" fill="%s">%s</text>
                </svg>
                """.formatted(
                WIDTH, HEIGHT, WIDTH, HEIGHT, dockNo,
                WIDTH - 1, HEIGHT - 1, frame, border,
                wand, sparkle, sparkle,
                text, codeBackground, codeText, dockNo
        );
    }
}

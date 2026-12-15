package com.shyid.dock;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class BadgeSvgTest {

    private static final String DOCK_NO = "SHY-A2B3C4D5";

    @Test
    void rendersSingleLineLightBadgeWithVectorMagicWandAndDockNumber() {
        String svg = BadgeSvg.render(DOCK_NO, false);

        assertThat(svg)
                .contains("width=\"248\"")
                .contains("height=\"36\"")
                .contains("viewBox=\"0 0 248 36\"")
                .contains("aria-label=\"ShyID已停靠 " + DOCK_NO + "\"")
                .contains("id=\"magic-wand\"")
                .contains(">ShyID已停靠</text>")
                .contains(">" + DOCK_NO + "</text>")
                .contains("#fffdfb")
                .contains("#e35d76")
                .doesNotContain("No." + DOCK_NO);
    }

    @Test
    void rendersDarkBadgeWithDarkSurfaceColors() {
        String svg = BadgeSvg.render(DOCK_NO, true);

        assertThat(svg)
                .contains("fill=\"#191417\"")
                .contains("stroke=\"#40373b\"")
                .contains("fill=\"#fffafc\"")
                .contains(">" + DOCK_NO + "</text>");
    }
}

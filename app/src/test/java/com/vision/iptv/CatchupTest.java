package com.vision.iptv;

import static org.junit.Assert.*;
import org.junit.Test;

public class CatchupTest {
    private static final String LIVE = "https://iptv.example/ch/index.m3u8";
    private static final long START = 1_700_000_000_000L, END = START + 3_600_000L, NOW = END + 60_000L;

    @Test public void appendPreservesSignedQueryAndExpandsDollarTokens() {
        String live = LIVE + "?token=a%2Bb%26c#fragment";
        String suffix = "?begin=$" + "{start}&length=$" + "{duration}&at=$" + "{timestamp}";
        String url = Catchup.from(live, "APPEND", suffix, "", 3).url(START, END, NOW);
        assertEquals(LIVE + "?token=a%2Bb%26c&begin=1700000000&length=3600&at=1700003660", url);
    }

    @Test public void declaredShiftWorksWithOrWithoutQuery() {
        assertEquals(LIVE + "?utc=1700000000&lutc=1700003660",
                Catchup.from(LIVE, "shift", "", "", 1).url(START, END, NOW));
        assertEquals(LIVE + "?a=1&utc=1700000000&lutc=1700003660",
                Catchup.from(LIVE + "?a=1", "shift", "", "", 1).url(START, END, NOW));
    }

    @Test public void fullTemplateWinsOverManualSettingAndKeepsOffsets() {
        String template = "https://replay.example/{utc}/{end}/{offset:60}/{duration:60}";
        assertEquals("https://replay.example/1700000000/1700003600/61/60",
                Catchup.from(LIVE, "default", template, "{url}&other={utc}", 1).url(START, END, NOW));
        assertEquals(LIVE + "?at=1700000000", Catchup.from(LIVE, "", "", "{url}&at={utc}", 1).url(START, END, NOW));
    }

    @Test public void flussonicKeepsTrackAndAuthAndUsesFiniteWindow() {
        String live = "https://iptv.example/s/tracks-v1a2/mono.fmp4.m3u8?token=abc";
        assertEquals("https://iptv.example/s/tracks-v1a2/mono-1700000000-3600.fmp4.m3u8?token=abc",
                Catchup.from(live, "fs", "", "", 3).url(START, END, NOW));
    }

    @Test public void unknownPathsAndPlaceholdersDoNotOfferLiveAsReplay() {
        for (String invalid : new String[]{"", LIVE, "{url}", "?stamp={now}", "?start={utc}&bad={UNKNOWN}",
                "?d={offset:0}", "file:///x/{utc}", "https://u:p@iptv.example/{start}", LIVE+"#at={utc}"}) {
            assertSame(invalid, Catchup.NONE, Catchup.from(LIVE, "", invalid, "", 7));
        }
        assertSame(Catchup.NONE, Catchup.from("https://iptv.example/s/other", "flussonic", "", "", 2));
        assertSame(Catchup.NONE, Catchup.from(LIVE, "none", "?s={utc}", "", 1));
        assertSame(Catchup.NONE, Catchup.from(LIVE, "shift", "", "", 0));
    }

    @Test public void onlyFinishedProgrammesWithinProviderRetentionCanPlay() {
        Catchup replay = Catchup.from(LIVE, "shift", "", "", 1);
        assertTrue(replay.canPlay(START, END, END));
        assertTrue(replay.canPlay(START, END, START + 86_400_000L));
        assertFalse(replay.canPlay(START, END, START + 86_400_001L));
        assertNull(replay.url(START, END, END - 1));
        assertNull(replay.url(START, END, START - 1));
        assertNull(replay.url(START, START, NOW));
    }
}

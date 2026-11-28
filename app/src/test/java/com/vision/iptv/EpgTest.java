package com.vision.iptv;

import static org.junit.Assert.*;
import java.io.*;
import java.text.SimpleDateFormat;
import java.util.*;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.kxml2.io.KXmlParser;

public class EpgTest {
    @Rule public TemporaryFolder folder = new TemporaryFolder();
    private final long now = System.currentTimeMillis();
    private final Epg.Selection selected = new Epg.Selection();

    private String programme(String id, String title) {
        SimpleDateFormat fmt = new SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("GMT+03:00"));
        return "<programme channel='"+id+"' start='"+fmt.format(new Date(now-60000))
                +"' stop='"+fmt.format(new Date(now+60000))+"'><title>"+title
                +"</title><desc>Описание выпуска</desc></programme>";
    }

    private Epg parse(String body, boolean economical) throws Exception {
        KXmlParser parser = new KXmlParser();
        parser.setInput(new StringReader("<tv>"+body+"</tv>"));
        return Epg.parse(parser, selected, economical, now);
    }

    @Test public void matchesTagThenLabelAndKeepsCompactDescriptionsAfterRestart() throws Exception {
        selected.add("old-id", "НОВОСТИ_24", "Канал из списка");
        selected.add("", "", "Кино");
        String xml = "<channel id='n'><display-name>Новости  24</display-name></channel>"
                +"<channel id='k'><display-name>Кино</display-name></channel>"
                +programme("n","Выпуск")+programme("k","Фильм")+programme("other","Другое");
        Epg epg = parse(xml, true);
        File file = new File(folder.getRoot(), "epg_fixture.bin");
        epg.writeCache(file);
        for (Epg guide : Arrays.asList(epg, Epg.readCache(file, selected, true))) {
            assertEquals("n", guide.channelId("old-id", "Новости_24", "Кино"));
            assertEquals("k", guide.channelId("", "", "кино"));
            assertEquals("Описание выпуска", guide.current("n").description);
            assertFalse(guide.entries.containsKey("other"));
        }
    }

    @Test public void exactIdsWinAndAmbiguousNamesCannotPickARegionalFeed() throws Exception {
        selected.add("west", "", "Канал");
        String xml="<channel id='east'><display-name>Канал</display-name></channel>"
                +"<channel id='west'><display-name>Канал</display-name></channel>"
                +programme("east","Восток")+programme("west","Запад");
        Epg guide = parse(xml, false);
        assertEquals("west", guide.channelId("west", "", "Канал"));
        assertEquals("", guide.channelId("", "", "Канал"));
        assertEquals("", guide.channelId("", "", "Канал +2"));
    }

    @Test public void supportsExactIdWithoutChannelDefinitionsButDoesNotGuessNames() throws Exception {
        selected.add("x", "", "Канал");
        Epg guide = parse(programme("x","Сейчас")+programme("not-in-list","Фильм"), false);
        assertEquals("Сейчас", guide.current(guide.channelId("x", "", "Канал")).title);
        assertEquals("", guide.channelId("", "", "Канал"));
        assertEquals(1, guide.entries.size());
    }

    @Test public void oldCacheStillProvidesAnExactIdWhenOffline() throws Exception {
        selected.add("x", "", "Канал");
        File file = folder.newFile("legacy.bin");
        try (DataOutputStream out = new DataOutputStream(new FileOutputStream(file))) {
            out.writeInt(0x45504731); out.writeInt(1);
            out.writeUTF("x"); out.writeLong(now-60000); out.writeLong(now+60000);
            out.writeUTF("Передача"); out.writeUTF("Описание");
        }
        assertEquals("Передача", Epg.readCache(file, selected, false).current("x").title);
    }

    @Test public void cacheIdentityIncludesNamesAndIsIndependentOfPlaylistOrder() {
        Epg.Selection a=new Epg.Selection(), b=new Epg.Selection();
        a.add("x","A","B"); a.add("y","","C");
        b.add("y","","C"); b.add("x","A","B");
        assertEquals(a.cacheKey("url",false), b.cacheKey("url",false));
        b.add("x","","Новое имя");
        assertNotEquals(a.cacheKey("url",false), b.cacheKey("url",false));
        assertNotEquals(a.cacheKey("url",true), a.cacheKey("url",false));
    }

    @Test public void parsesLocalOffsetsAndTimesWithMinutePrecision() {
        assertEquals(Epg.time("20261128200000 +0300"), Epg.time("202611281700"));
        assertEquals(0, Epg.time("20261128200000 +0300junk"));
    }
}

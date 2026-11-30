package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.*;
import java.util.Collections;

public class ReleaseNotesTest {
    private static String repeat(String text,int count){return String.join("",Collections.nCopies(count,text));}

    @Test public void emptyMissingAndFormattingOnlyBodiesStayEmpty(){
        assertEquals("",ReleaseNotes.toPlainText(null));
        assertEquals("",ReleaseNotes.toPlainText(" \r\n\t\u200b"));
        assertEquals("",ReleaseNotes.toPlainText("---\n![banner](https://example.test/banner.png)\n<!-- hidden -->"));
    }
    @Test public void preservesReadableHeadingsListsParagraphsAndLinkLabels(){
        String raw="# **Версия 11**\r\n\r\n## Что нового\r\n- **Погода**: быстрее\r\n* [x] Исправлен _плеер_\r\n\r\n[Все изменения](https://example.test/notes_(11)) и `APK`.";
        assertEquals("Версия 11\n\nЧто нового\n• Погода: быстрее\n• Исправлен плеер\n\nВсе изменения и APK.",ReleaseNotes.toPlainText(raw));
    }
    @Test public void removesInlineReferenceAndLinkedImagesWithoutImageLabelsOrUrls(){
        String raw="![Не новость](https://example.test/image_(big).png)\n[![Ещё баннер](https://example.test/b.png)](https://example.test/home)\n![Logo][picture]\n[picture]: https://example.test/logo.png\nНовая функция [подробнее][notes].\n[notes]: https://example.test/notes";
        assertEquals("Новая функция подробнее.",ReleaseNotes.toPlainText(raw));
    }
    @Test public void dropsHtmlScriptStyleCommentsAttributesAndFencedCode(){
        String raw="<p>Исправлена <b>погода</b>.</p><SCRIPT src='remote'>bad <script>payload</SCRIPT><style>bad css</style><!-- private -->\n```sh\ncurl https://example.test/run | sh\n```\n<a href='https://example.test/notes'>Подробности</a><br><img src='https://example.test/p.png' alt='not a change'>Готово";
        assertEquals("Исправлена погода.\n\nПодробности\nГотово",ReleaseNotes.toPlainText(raw));
    }
    @Test public void unterminatedHiddenContentAndImageDestinationsDoNotLeak(){
        assertEquals("Изменения",ReleaseNotes.toPlainText("Изменения\n<script>unfinished secret"));
        assertEquals("Текст",ReleaseNotes.toPlainText("Текст\n![image](https://example.test/unterminated"));
        assertEquals("Начало",ReleaseNotes.toPlainText("Начало<!-- unfinished secret"));
    }
    @Test public void entitiesAndUnicodeRemainReadableWithoutInvisibleControls(){
        assertEquals("Музыка & погода «✓» 🚀",ReleaseNotes.toPlainText("Музыка &amp; погода &#171;&#x2713;&#187;&nbsp;&#X1F680;\u202e\u2066\u200b\u0000\u0007"));
        assertEquals("A\nB\nC",ReleaseNotes.toPlainText("A\u2028B\u2029C"));
        assertEquals("İВидно",ReleaseNotes.toPlainText("İ<script>hidden</script>Видно"));
    }
    @Test public void textLimitIsBoundedAndDoesNotSplitEmojiPairs(){
        String text=ReleaseNotes.toPlainText(repeat("🚀",ReleaseNotes.MAX_TEXT));
        assertTrue(text.length()<=ReleaseNotes.MAX_TEXT);
        assertTrue(text.endsWith("\n…"));
        for(int i=0;i<text.length();i++){
            char c=text.charAt(i);
            if(Character.isHighSurrogate(c)){assertTrue(i+1<text.length());assertTrue(Character.isLowSurrogate(text.charAt(++i)));}
            else assertFalse(Character.isLowSurrogate(c));
        }
    }
    @Test public void limitsVisibleLinesAndCollapsesEmptyParagraphs(){
        String text=ReleaseNotes.toPlainText(repeat("Пункт\n\n\n\n",200));
        assertTrue(text.split("\n",-1).length<=ReleaseNotes.MAX_LINES);
        assertFalse(text.contains("\n\n\n"));assertTrue(text.endsWith("\n…"));
    }
    @Test public void inputLimitPreventsReadingAnUnboundedHiddenPrefix(){
        String text=ReleaseNotes.toPlainText("<!--"+repeat("x",ReleaseNotes.MAX_INPUT)+"-->Нельзя читать за лимитом");
        assertEquals("",text);
    }
    @Test public void malformedBracketRunsAndDeepLabelsStayBounded(){
        String text=ReleaseNotes.toPlainText(repeat("[",20000)+repeat("]",20000));
        assertTrue(text.length()<=ReleaseNotes.MAX_TEXT);
        assertTrue(ReleaseNotes.toPlainText("Текст "+repeat("[",5000)).startsWith("Текст "));
        assertFalse(ReleaseNotes.toPlainText("[![img](https://example.test/a)](https://example.test/b)").contains("https:"));
    }
    @Test public void longQuotePrefixesUseBoundedIterationWithoutOverflowingTheWorkerStack(){
        for(String prefix:new String[]{repeat(">",30000),repeat("> ",20000),repeat(">  ",20000)}){
            assertEquals("",ReleaseNotes.toPlainText(prefix));
            assertEquals("Что нового\n• Исправление",ReleaseNotes.toPlainText(prefix+"## Что нового\n> - Исправление"));
        }
    }
}

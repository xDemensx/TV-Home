package com.gathin.tvhome;

import org.junit.Test;
import static org.junit.Assert.*;
import java.nio.file.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;
import java.util.stream.Stream;

public class PublicAssetsTest {
    private Path assets() {
        Path path=Paths.get("src/main/assets");
        if(!Files.isDirectory(path))path=Paths.get("app/src/main/assets");
        assertTrue("Run from the app or launcher directory",Files.isDirectory(path));return path;
    }
    @Test public void lightweightBetaContainsNoBundledVideosOrRestrictedCollections() throws Exception {
        Path a=assets();assertEquals("[]",new String(Files.readAllBytes(a.resolve("live-catalog.json")),java.nio.charset.StandardCharsets.UTF_8).trim());
        try(Stream<Path> files=Files.walk(a)) {
            for(Path p:(Iterable<Path>)files::iterator) {
                String name=p.getFileName().toString().toLowerCase(Locale.ROOT);
                assertFalse(name,name.endsWith(".mp4")||name.endsWith(".mov")||name.endsWith(".webm"));
                assertFalse(name,name.contains("macos")||name.contains("harry"));
            }
        }
    }
    @Test public void allNineStandardPhotosRemainNativeFourKAndHaveThumbnails() throws Exception {
        Path a=assets();String catalog=new String(Files.readAllBytes(a.resolve("wallpapers.json")),java.nio.charset.StandardCharsets.UTF_8);
        Matcher files=Pattern.compile("\\\"image_asset\\\"\\s*:\\s*\\\"([^\\\"]+)\\\"").matcher(catalog);int count=0;
        while(files.find()) {
            Path image=a.resolve(files.group(1));int[] dimensions=webpSize(Files.readAllBytes(image));
            assertArrayEquals(image.toString(),new int[]{3840,2160},dimensions);count++;
        }
        assertEquals(9,count);
        try(Stream<Path> thumbs=Files.list(a.resolve("wallpaper-thumbs"))){assertEquals(9,thumbs.count());}
        assertEquals(9,count(catalog,"\"license\": \"CC0-1.0\""));
    }
    @Test public void onlyOriginalAndApacheLawniconsAreBundled() throws Exception {
        Path a=assets();try(Stream<Path> dirs=Files.list(a.resolve("icon-packs"))) {
            List<String> packs=new ArrayList<>();dirs.filter(Files::isDirectory).forEach(p->packs.add(p.getFileName().toString()));
            assertEquals(Collections.singletonList("lawnicons"),packs);
        }
        String manifest=new String(Files.readAllBytes(a.resolve("icon-packs/manifest.json")),java.nio.charset.StandardCharsets.UTF_8);
        assertFalse(manifest.contains("\"delta\""));assertTrue(manifest.contains("\"lawnicons\""));
        assertTrue(Files.isRegularFile(a.resolve("licenses/PROJECT-MIT.txt")));
        assertTrue(new String(Files.readAllBytes(a.resolve("THIRD-PARTY-NOTICES.txt")),java.nio.charset.StandardCharsets.UTF_8).contains("DMLauncherComfort"));
    }
    @Test public void modifiedReservedFontUsesItsNewFamilyAndValidSfntChecksum() throws Exception {
        byte[] data=Files.readAllBytes(assets().resolve("../res/font/tcl_comfortaa.ttf").normalize());
        ByteBuffer b=ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN);int tables=b.getShort(4)&65535;int offset=-1;
        for(int i=0;i<tables;i++)if(b.getInt(12+i*16)==0x6e616d65)offset=b.getInt(20+i*16);
        assertTrue(offset>=0);int records=b.getShort(offset+2)&65535,strings=b.getShort(offset+4)&65535;boolean family=false,postscript=false;
        for(int i=0;i<records;i++) {
            int p=offset+6+i*12,platform=b.getShort(p)&65535,id=b.getShort(p+6)&65535,length=b.getShort(p+8)&65535,at=b.getShort(p+10)&65535;
            if(platform!=3&&platform!=0)continue;
            String value=new String(data,offset+strings+at,length,StandardCharsets.UTF_16BE);
            if(id==1){assertEquals("DMLauncherComfort",value);family=true;}
            if(id==6){assertEquals("DMLauncherComfort-Regular",value);postscript=true;}
        }
        assertTrue(family&&postscript);long checksum=0;
        for(int i=0;i<data.length;i+=4){long word=0;for(int j=0;j<4;j++)word=(word<<8)|(i+j<data.length?data[i+j]&255:0);checksum=(checksum+word)&0xffffffffL;}
        assertEquals(0xb1b0afbaL,checksum);
    }
    private static int count(String text,String token){int result=0,at=0;while((at=text.indexOf(token,at))>=0){result++;at+=token.length();}return result;}
    private static int[] webpSize(byte[] data) {
        assertTrue(data.length>=30);assertEquals("RIFF",new String(data,0,4,StandardCharsets.US_ASCII));assertEquals("WEBP",new String(data,8,4,StandardCharsets.US_ASCII));
        String type=new String(data,12,4,StandardCharsets.US_ASCII);
        if(type.equals("VP8X"))return new int[]{1+u24(data,24),1+u24(data,27)};
        if(type.equals("VP8 "))return new int[]{((data[26]&255)|((data[27]&255)<<8))&0x3fff,((data[28]&255)|((data[29]&255)<<8))&0x3fff};
        assertEquals("VP8L",type);long bits=0;for(int i=0;i<4;i++)bits|=(long)(data[21+i]&255)<<(8*i);
        return new int[]{1+(int)(bits&0x3fff),1+(int)((bits>>14)&0x3fff)};
    }
    private static int u24(byte[] bytes,int at){return(bytes[at]&255)|((bytes[at+1]&255)<<8)|((bytes[at+2]&255)<<16);}
}

package com.gathin.tvhome;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Bounded release-body preview. Plain text only: no HTML, link handling or image requests. */
final class ReleaseNotes {
    static final int MAX_INPUT = 64 * 1024, MAX_TEXT = 8 * 1024, MAX_LINES = 120;
    private static final Pattern ENTITIES = Pattern.compile("&(#[xX][0-9a-fA-F]{1,6}|#[0-9]{1,7}|amp|lt|gt|quot|apos|nbsp);");
    private static final Pattern REFERENCE = Pattern.compile("^ {0,3}\\[[^\\]]+\\]:.*$");
    private static final Pattern HEADING = Pattern.compile("^ {0,3}#{1,6}\\s+|\\s+#+\\s*$");
    private static final Pattern BULLET = Pattern.compile("^\\s*[-+*]\\s+(?:\\[[ xX]\\]\\s*)?");
    private static final Pattern EMPHASIS = Pattern.compile("(?<![\\p{L}\\p{N}])([*_])([^*_\\n]+)\\1(?![\\p{L}\\p{N}])");
    private ReleaseNotes(){}

    static String toPlainText(String raw) {
        if(raw==null||raw.isEmpty())return "";
        int end=Math.min(raw.length(),MAX_INPUT);
        if(end<raw.length()&&end>0&&Character.isHighSurrogate(raw.charAt(end-1)))end--;
        boolean shortened=end<raw.length();
        String value=controls(entities(raw.substring(0,end))).replace("\r\n","\n").replace('\r','\n');
        value=html(value);
        StringBuilder text=new StringBuilder();
        String fence="";boolean blank=false;int lines=0;
        for(String source:value.split("\n",-1)){
            String line=source.trim();
            if(line.startsWith("```")||line.startsWith("~~~")){
                String marker=line.substring(0,3);
                if(fence.isEmpty())fence=marker;else if(fence.equals(marker))fence="";
                continue;
            }
            if(!fence.isEmpty()||REFERENCE.matcher(source).matches())continue;
            line=HEADING.matcher(withoutQuotePrefix(line)).replaceAll("");
            line=BULLET.matcher(line).replaceFirst("• ");
            if(line.matches("[-*_]{3,}|={3,}"))continue;
            line=inline(line).replace("**","").replace("__","").replace("~~","").replace("`","");
            line=EMPHASIS.matcher(line).replaceAll("$2").replaceAll("[\\t\\x0B\\f ]+"," ").trim();
            if(line.isEmpty()){if(text.length()>0)blank=true;continue;}
            String separator=text.length()==0?"":blank?"\n\n":"\n";
            int addedLines=separator.length()==0?1:separator.length();
            if(lines+addedLines>MAX_LINES-1||text.length()+separator.length()+line.length()>MAX_TEXT-2){
                int remaining=MAX_TEXT-2-text.length()-separator.length();
                if(lines+addedLines<=MAX_LINES-1&&remaining>0){
                    int cut=Math.min(remaining,line.length());
                    if(cut>0&&Character.isHighSurrogate(line.charAt(cut-1)))cut--;
                    text.append(separator).append(line,0,cut);
                }
                shortened=true;break;
            }
            text.append(separator).append(line);lines+=addedLines;blank=false;
        }
        if(shortened&&text.length()>0)text.append("\n…");
        return text.toString();
    }

    private static String withoutQuotePrefix(String line){
        int start=0;
        while(start<line.length()&&line.charAt(start)=='>'){
            start++;
            while(start<line.length()&&Character.isWhitespace(line.charAt(start)))start++;
        }
        return line.substring(start);
    }

    /** Keep a link's label, discard image labels and destinations, including nested URL parentheses. */
    private static String inline(String line){return inline(line,0);}
    private static String inline(String line,int depth){
        if(depth>=8)return "";
        StringBuilder out=new StringBuilder();
        for(int i=0;i<line.length();){
            char c=line.charAt(i);
            if(c=='\\'&&i+1<line.length()){out.append(line.charAt(i+1));i+=2;continue;}
            boolean image=c=='!'&&i+1<line.length()&&line.charAt(i+1)=='[';
            int opening=image?i+1:i;
            if(image||c=='['){
                int closing=closing(line,opening,'[',']');
                if(closing>=0){
                    int after=closing+1;
                    if(after<line.length()&&(line.charAt(after)=='('||line.charAt(after)=='[')){
                        char start=line.charAt(after);int finish=closing(line,after,start,start=='('?')':']');
                        if(!image)out.append(inline(line.substring(opening+1,closing),depth+1));
                        i=finish<0?line.length():finish+1;continue;
                    }
                    if(image){i=after;continue;}
                    out.append(line,i,after);i=after;continue;
                }else{if(!image)out.append(line.substring(i));break;}
            }
            out.append(c);i++;
        }
        return out.toString();
    }
    private static int closing(String value,int from,char opening,char ending){
        int depth=0;
        for(int i=from;i<value.length();i++){
            char c=value.charAt(i);if(c=='\\'){i++;continue;}
            if(c==opening)depth++;else if(c==ending&&--depth==0)return i;
        }
        return -1;
    }
    private static String html(String text){
        char[] folded=text.toCharArray();for(int i=0;i<folded.length;i++)if(folded[i]>='A'&&folded[i]<='Z')folded[i]=(char)(folded[i]+('a'-'A'));
        String lower=new String(folded);StringBuilder out=new StringBuilder();
        for(int i=0;i<text.length();){
            if(text.startsWith("<!--",i)){
                int end=text.indexOf("-->",i+4);i=end<0?text.length():end+3;continue;
            }
            if(text.charAt(i)=='<'){
                int start=i+1;boolean closing=start<text.length()&&text.charAt(start)=='/';
                if(closing)start++;
                int stop=start;while(stop<text.length()&&((text.charAt(stop)>='a'&&text.charAt(stop)<='z')||(text.charAt(stop)>='A'&&text.charAt(stop)<='Z')||(stop>start&&Character.isDigit(text.charAt(stop)))))stop++;
                if(stop>start){
                    int end=text.indexOf('>',stop);if(end<0)break;
                    String tag=lower.substring(start,stop);
                    if(!closing&&(tag.equals("script")||tag.equals("style"))){
                        int close=lower.indexOf("</"+tag,end+1);
                        int finish=close<0?-1:text.indexOf('>',close+2+tag.length());
                        i=finish<0?text.length():finish+1;continue;
                    }
                    if(tag.equals("br")||(closing&&(tag.equals("p")||tag.equals("div")||tag.equals("li")||tag.matches("h[1-6]"))))out.append('\n');
                    i=end+1;continue;
                }
            }
            out.append(text.charAt(i++));
        }
        return out.toString();
    }
    private static String controls(String text){
        StringBuilder result=new StringBuilder(text.length());
        for(int i=0;i<text.length();){
            int c=text.codePointAt(i);i+=Character.charCount(c);int type=Character.getType(c);
            if(c=='\n'||c=='\r')result.append((char)c);
            else if(c=='\t'||c==0xa0)result.append(' ');
            else if(type==Character.LINE_SEPARATOR||type==Character.PARAGRAPH_SEPARATOR)result.append('\n');
            else if(type!=Character.CONTROL&&type!=Character.FORMAT&&type!=Character.SURROGATE)result.appendCodePoint(c);
        }
        return result.toString();
    }
    private static String entities(String text){
        Matcher matcher=ENTITIES.matcher(text);StringBuffer result=new StringBuffer();
        while(matcher.find()){
            String entity=matcher.group(1),replacement=matcher.group();
            if(entity.startsWith("#")){
                try{
                    int c=entity.startsWith("#x")||entity.startsWith("#X")?Integer.parseInt(entity.substring(2),16):Integer.parseInt(entity.substring(1));
                    if(Character.isValidCodePoint(c)&&!(c>=0xd800&&c<=0xdfff))replacement=new String(Character.toChars(c));
                }catch(NumberFormatException ignored){}
            }else switch(entity.toLowerCase(Locale.ROOT)){
                case "amp":replacement="&";break;case "lt":replacement="<";break;case "gt":replacement=">";break;
                case "quot":replacement="\"";break;case "apos":replacement="'";break;case "nbsp":replacement=" ";break;
                default:break;
            }
            matcher.appendReplacement(result,Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(result);return result.toString();
    }
}

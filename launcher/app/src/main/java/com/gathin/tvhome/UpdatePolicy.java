package com.gathin.tvhome;

import java.net.URI;
import java.util.*;
import java.util.regex.*;

/** Release selection and trust boundaries, independent of Android and the network. */
final class UpdatePolicy {
    static final String REPOSITORY = "https://github.com/xDemensx/TV-Home";
    static final String API = "https://api.github.com/repos/xDemensx/TV-Home/releases?per_page=30";
    static final long MAX_APK = 64L * 1024 * 1024;
    private static final Pattern VERSION = Pattern.compile("v?([0-9]{1,6})\\.([0-9]{1,6})\\.([0-9]{1,6})(?:-(alpha|beta|rc)\\.?([0-9]{1,6}))?");
    static final class Version implements Comparable<Version> {
        final int major, minor, patch, stage, sequence;
        Version(Matcher m) { major=Integer.parseInt(m.group(1));minor=Integer.parseInt(m.group(2));patch=Integer.parseInt(m.group(3));stage=m.group(4)==null?3:Arrays.asList("alpha","beta","rc").indexOf(m.group(4));sequence=m.group(5)==null?0:Integer.parseInt(m.group(5)); }
        @Override public int compareTo(Version b) {
            int[] aValues={major,minor,patch,stage,sequence},bValues={b.major,b.minor,b.patch,b.stage,b.sequence};
            for(int i=0;i<aValues.length;i++){int result=Integer.compare(aValues[i],bValues[i]);if(result!=0)return result;}return 0;
        }
    }
    static Version version(String text) { Matcher m=VERSION.matcher(text==null?"":text);return m.matches()?new Version(m):null; }
    static boolean newer(String candidate,String installed) { Version a=version(candidate),b=version(installed);return a!=null&&b!=null&&a.compareTo(b)>0; }
    static boolean sameVersion(String a,String b) { Version x=version(a),y=version(b);return x!=null&&y!=null&&x.compareTo(y)==0; }
    static String digest(String text) { return text!=null&&text.matches("sha256:[0-9a-fA-F]{64}")?text.substring(7).toLowerCase(Locale.ROOT):""; }
    static boolean downloadUrl(String text,boolean redirected) {
        try {
            URI u=new URI(text);if(!"https".equals(u.getScheme())||u.getRawUserInfo()!=null||u.getRawFragment()!=null||(u.getPort()!=-1&&u.getPort()!=443))return false;
            if("github.com".equals(u.getHost()))return u.getRawPath().startsWith("/xDemensx/TV-Home/releases/download/")&&!u.getRawPath().contains("..")&&!u.getRawPath().contains("%2e")&&!u.getRawPath().contains("%2E");
            return redirected&&("release-assets.githubusercontent.com".equals(u.getHost())||"objects.githubusercontent.com".equals(u.getHost()));
        } catch(Exception invalid){return false;}
    }
    static final class Asset {
        final String name,url,sha256;final long size;
        Asset(String name,String url,String digest,long size){this.name=name;this.url=url;this.sha256=UpdatePolicy.digest(digest);this.size=size;}
        boolean usable(String tag){
            String value=tag.startsWith("v")?tag.substring(1):tag;
            boolean projectName=name.equals("DM-Launcher-"+value+".apk")||name.equals("TVHome-"+value+".apk");
            return projectName&&size>0&&size<=MAX_APK&&!sha256.isEmpty()&&downloadUrl(url,false);
        }
    }
    static final class Release {
        final String tag,notes;final boolean draft,prerelease;final List<Asset> assets;
        Release(String tag,boolean draft,boolean prerelease,List<Asset> assets){this(tag,draft,prerelease,assets,"");}
        Release(String tag,boolean draft,boolean prerelease,List<Asset> assets,String rawBody){this.tag=tag;this.draft=draft;this.prerelease=prerelease;this.assets=assets;this.notes=ReleaseNotes.toPlainText(rawBody);}
        Asset apk(){
            // Prefer the current brand; an identical compatibility alias serves older clients.
            for(Asset a:assets)if(a.name.startsWith("DM-Launcher-")&&a.usable(tag))return a;
            for(Asset a:assets)if(a.usable(tag))return a;
            return null;
        }
    }
    static Release newest(List<Release> releases,String installed) {
        Release best=null;
        for(Release r:releases)if(!r.draft&&newer(r.tag,installed)&&(best==null||newer(r.tag,best.tag)))best=r;
        return best;
    }
    /** Read the installed release's notes without treating that release as an update. */
    static Release installedRelease(List<Release> releases,String installed) {
        for(Release r:releases)if(!r.draft&&sameVersion(r.tag,installed))return r;
        return null;
    }
    static boolean sameSigners(List<String> current,List<String> candidate) {
        return current!=null&&candidate!=null&&!current.isEmpty()&&!candidate.isEmpty()&&new HashSet<>(current).equals(new HashSet<>(candidate));
    }
}

package com.gathin.tvhome;

import java.net.URI;
import java.net.URLEncoder;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;

/** Public GitHub repository coordinates; URLs are built from validated components. */
final class GitHubWallpaperSource {
    final String owner,repo,ref,folder;
    GitHubWallpaperSource(String owner,String repo,String ref,String folder) {
        if(owner==null||!owner.matches("[A-Za-z0-9][A-Za-z0-9-]{0,38}")||!component(repo))throw new IllegalArgumentException("Некорректный адрес репозитория");
        if(!ref.isEmpty()&&!validRef(ref))throw new IllegalArgumentException("Некорректная ветка");
        if(!safePath(folder,true)||folder.split("/").length>8)throw new IllegalArgumentException("Некорректная папка");
        this.owner=owner;this.repo=repo;this.ref=ref;this.folder=folder;
    }
    static GitHubWallpaperSource parse(String input,String branch,String directory) {
        input=input==null?"":input.trim();if(input.length()>2048)throw new IllegalArgumentException("Адрес слишком длинный");if(!input.contains("://"))input="https://"+(input.startsWith("github.com/")?input:"github.com/"+input);
        URI uri;try{uri=new URI(input);}catch(Exception e){throw new IllegalArgumentException("Введите адрес GitHub-репозитория");}
        if(!"https".equalsIgnoreCase(uri.getScheme())||!"github.com".equalsIgnoreCase(uri.getHost())||uri.getUserInfo()!=null||uri.getPort()!=-1||uri.getQuery()!=null||uri.getFragment()!=null)throw new IllegalArgumentException("Нужен HTTPS-адрес github.com");
        String raw=uri.getRawPath();while(raw.endsWith("/"))raw=raw.substring(0,raw.length()-1);
        String[] parts=raw.split("/",-1);if(parts.length<3)throw new IllegalArgumentException("Укажите владельца и репозиторий");
        String owner=decode(parts[1]),repo=decode(parts[2]);if(repo.endsWith(".git"))repo=repo.substring(0,repo.length()-4);
        String ref="",folder="";
        if(parts.length>3){if(parts.length<5||!parts[3].equals("tree"))throw new IllegalArgumentException("Поддерживаются адреса репозитория и /tree/ветка/папка");ref=decode(parts[4]);StringBuilder path=new StringBuilder();for(int i=5;i<parts.length;i++){if(path.length()>0)path.append('/');path.append(decode(parts[i]));}folder=path.toString();}
        if(branch!=null&&!branch.trim().isEmpty())ref=branch.trim();if(directory!=null&&!directory.trim().isEmpty())folder=directory.trim();
        return new GitHubWallpaperSource(owner,repo,ref,folder);
    }
    String repositoryUrl(){return "https://github.com/"+owner+"/"+repo;}
    String repositoryApi(){return "https://api.github.com/repos/"+owner+"/"+repo;}
    String commitApi(String branch){if(!validRef(branch))throw new IllegalArgumentException("Некорректная ветка");return repositoryApi()+"/commits/"+encode(branch);}
    String treeApi(String sha,boolean recursive){if(!sha(sha))throw new IllegalArgumentException("Некорректное дерево");return repositoryApi()+"/git/trees/"+sha+(recursive?"?recursive=1":"");}
    String rawUrl(String commit,String path){if(!sha(commit)||!safePath(path,false))throw new IllegalArgumentException("Некорректное изображение");return "https://raw.githubusercontent.com/"+owner+"/"+repo+"/"+commit+"/"+encodePath(path);}
    String fingerprint(){return hash(owner.toLowerCase(Locale.ROOT)+"/"+repo.toLowerCase(Locale.ROOT)+"\n"+ref+"\n"+folder);}
    static String key(String repository,String commit,String path,String blob){return hash(repository.toLowerCase(Locale.ROOT)+"\n"+commit+"\n"+path+"\n"+blob);}
    static boolean sha(String value){return value!=null&&value.matches("[0-9a-f]{40}");}
    static boolean cacheKey(String value){return value!=null&&value.matches("[0-9a-f]{64}");}
    static boolean imagePath(String path){if(!safePath(path,false))return false;String p=path.toLowerCase(Locale.ROOT);return p.endsWith(".jpg")||p.endsWith(".jpeg")||p.endsWith(".png")||p.endsWith(".webp");}
    static boolean safePath(String path,boolean emptyAllowed){
        if(path==null||path.length()>512||path.isEmpty()&&!emptyAllowed||path.startsWith("/")||path.endsWith("/")||path.indexOf('\\')>=0||path.indexOf(':')>=0)return false;
        if(path.isEmpty())return emptyAllowed;
        for(String part:path.split("/",-1)){if(part.isEmpty()||part.equals(".")||part.equals(".."))return false;for(int i=0;i<part.length();i++)if(Character.isISOControl(part.charAt(i)))return false;}
        return true;
    }
    static boolean trustedNetworkUrl(String value){
        try{URI u=new URI(value);String host=u.getHost();return "https".equalsIgnoreCase(u.getScheme())&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)&&u.getFragment()==null&&("api.github.com".equalsIgnoreCase(host)||"raw.githubusercontent.com".equalsIgnoreCase(host));}catch(Exception e){return false;}
    }
    private static boolean component(String value){return value!=null&&value.matches("[A-Za-z0-9_.-]{1,100}")&&!value.equals(".")&&!value.equals("..");}
    private static boolean validRef(String value){if(value==null||value.length()>200||!safePath(value,false)||value.contains("..")||value.contains("@{")||value.endsWith("."))return false;for(int i=0;i<value.length();i++)if(Character.isWhitespace(value.charAt(i))||"~^?*[\\".indexOf(value.charAt(i))>=0)return false;for(String part:value.split("/"))if(part.startsWith(".")||part.endsWith(".lock"))return false;return true;}
    private static String encode(String value){try{return URLEncoder.encode(value,"UTF-8").replace("+","%20");}catch(java.io.UnsupportedEncodingException impossible){throw new IllegalStateException(impossible);}}
    private static String encodePath(String value){StringBuilder result=new StringBuilder();for(String part:value.split("/")){if(result.length()>0)result.append('/');result.append(encode(part));}return result.toString();}
    private static String decode(String value){try{return URLDecoder.decode(value.replace("+","%2B"),"UTF-8");}catch(Exception e){throw new IllegalArgumentException("Некорректный адрес");}}
    private static String hash(String value){try{byte[] digest=MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));StringBuilder s=new StringBuilder();for(byte b:digest)s.append(String.format(Locale.ROOT,"%02x",b&255));return s.toString();}catch(Exception e){throw new IllegalStateException(e);}}
}

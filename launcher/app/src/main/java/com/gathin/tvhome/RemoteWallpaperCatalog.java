package com.gathin.tvhome;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Bounded public GitHub REST reader. Called only by WallpaperSources' serial worker. */
final class RemoteWallpaperCatalog {
    static final int MAX_IMAGES=200,MAX_JSON=4*1024*1024;
    static final class Item {
        final String owner,repo,commit,path,blob,key;final long bytes;
        Item(String owner,String repo,String commit,String path,String blob,long bytes){
            GitHubWallpaperSource source=new GitHubWallpaperSource(owner,repo,"","");
            if(!GitHubWallpaperSource.sha(commit)||!GitHubWallpaperSource.sha(blob)||!GitHubWallpaperSource.imagePath(path)||bytes<=0||bytes>WallpaperCachePolicy.MAX_IMAGE_BYTES)throw new IllegalArgumentException("Некорректное изображение");
            this.owner=owner;this.repo=repo;this.commit=commit;this.path=path;this.blob=blob;this.bytes=bytes;key=GitHubWallpaperSource.key(source.repositoryUrl(),commit,path,blob);
        }
        String url(){return new GitHubWallpaperSource(owner,repo,"","").rawUrl(commit,path);}
        String credit(){return "GitHub · "+owner+"/"+repo+" · "+path;}
        JSONObject json() throws JSONException{return new JSONObject().put("owner",owner).put("repo",repo).put("commit",commit).put("path",path).put("blob",blob).put("bytes",bytes);}
        static Item fromJson(JSONObject j) throws JSONException{return new Item(j.getString("owner"),j.getString("repo"),j.getString("commit"),j.getString("path"),j.getString("blob"),j.getLong("bytes"));}
    }
    static final class Result {
        final List<Item> items;final String license;
        Result(List<Item> items,String license){this.items=Collections.unmodifiableList(new ArrayList<>(items));this.license=license;}
    }
    static Result fetch(GitHubWallpaperSource source) throws Exception {return fetch(source,()->true);}
    static Result fetch(GitHubWallpaperSource source,BooleanSupplier current) throws Exception {
        long deadline=System.nanoTime()+30_000_000_000L;BooleanSupplier valid=()->current.getAsBoolean()&&System.nanoTime()<deadline;
        JSONObject repository=json(source.repositoryApi(),valid);String ref=source.ref.isEmpty()?repository.getString("default_branch"):source.ref;
        JSONObject commit=json(source.commitApi(ref),valid);String commitSha=commit.getString("sha"),tree=commit.getJSONObject("commit").getJSONObject("tree").getString("sha");
        if(!GitHubWallpaperSource.sha(commitSha)||!GitHubWallpaperSource.sha(tree))throw new IOException("Некорректный ответ GitHub");
        if(!source.folder.isEmpty())for(String segment:source.folder.split("/")){
            JSONObject listing=json(source.treeApi(tree,false),valid);if(listing.optBoolean("truncated"))throw new IOException("Папка слишком большая");JSONArray entries=listing.getJSONArray("tree");String next=null;
            for(int i=0;i<entries.length();i++){JSONObject e=entries.optJSONObject(i);if(e!=null&&segment.equals(e.optString("path"))&&"tree".equals(e.optString("type"))){next=e.optString("sha");break;}}
            if(!GitHubWallpaperSource.sha(next))throw new IOException("Папка не найдена");tree=next;
        }
        JSONObject listing=json(source.treeApi(tree,true),valid);if(listing.optBoolean("truncated"))throw new IOException("Выберите папку поменьше");JSONArray entries=listing.getJSONArray("tree");if(entries.length()>20_000)throw new IOException("Выберите папку поменьше");List<Item> items=new ArrayList<>();
        for(int i=0;i<entries.length();i++){
            JSONObject e=entries.optJSONObject(i);if(e==null||!"blob".equals(e.optString("type"))||!e.optString("mode").matches("100(?:644|755)"))continue;
            String relative=e.optString("path"),path=source.folder.isEmpty()?relative:source.folder+"/"+relative;long size=e.optLong("size",-1);
            if(!GitHubWallpaperSource.imagePath(path)||!GitHubWallpaperSource.sha(e.optString("sha"))||size<=0||size>WallpaperCachePolicy.MAX_IMAGE_BYTES)continue;
            items.add(new Item(source.owner,source.repo,commitSha,path,e.getString("sha"),size));
            if(items.size()>=MAX_IMAGES)break;
        }
        items.sort(Comparator.comparing(e->e.path,String.CASE_INSENSITIVE_ORDER));JSONObject license=repository.optJSONObject("license");String name=license==null?"не указана":license.optString("spdx_id","не указана");if(name.length()>80||name.equals("NOASSERTION"))name="смотрите в репозитории";
        return new Result(items,name);
    }
    static HttpURLConnection connect(String address) throws IOException {
        for(int redirect=0;redirect<4;redirect++){
            if(!GitHubWallpaperSource.trustedNetworkUrl(address))throw new IOException("Неподдерживаемый адрес GitHub");
            HttpURLConnection c=(HttpURLConnection)new URL(address).openConnection();c.setConnectTimeout(8000);c.setReadTimeout(12000);c.setInstanceFollowRedirects(false);c.setRequestProperty("User-Agent","DM-Launcher/public-beta");c.setRequestProperty("Accept-Encoding","identity");
            if(new URL(address).getHost().equalsIgnoreCase("api.github.com")){c.setRequestProperty("Accept","application/vnd.github+json");c.setRequestProperty("X-GitHub-Api-Version","2026-03-10");}
            try{int code=c.getResponseCode();if(code>=300&&code<400){String location=c.getHeaderField("Location");c.disconnect();if(location==null)throw new IOException("Ошибка перенаправления");address=new URL(new URL(address),location).toString();continue;}
            if(code!=200){c.disconnect();throw new IOException(code==403||code==429?"Лимит GitHub: попробуйте позже":code==404?"Открытый репозиторий или ветка не найдены":"GitHub недоступен ("+code+")");}return c;}catch(IOException|RuntimeException failure){c.disconnect();throw failure;}
        }
        throw new IOException("Слишком много перенаправлений");
    }
    private static JSONObject json(String url,BooleanSupplier valid) throws Exception {
        if(!valid.getAsBoolean())throw new InterruptedIOException("Запрос отменён или истекло время ожидания");
        HttpURLConnection c=connect(url);
        try(InputStream in=c.getInputStream();ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
            if(c.getContentLengthLong()>MAX_JSON)throw new IOException("Каталог слишком большой");byte[] buffer=new byte[16384];int n;
            while((n=in.read(buffer))!=-1){if(Thread.currentThread().isInterrupted()||!valid.getAsBoolean())throw new InterruptedIOException("Запрос отменён или истекло время ожидания");if(bytes.size()+n>MAX_JSON)throw new IOException("Каталог слишком большой");bytes.write(buffer,0,n);}
            return new JSONObject(bytes.toString(StandardCharsets.UTF_8.name()));
        }finally{c.disconnect();}
    }
}

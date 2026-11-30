package com.gathin.tvhome;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.function.*;

/** Bounded HTTPS only, explicit redirect allow-list and digest-checked private downloads. */
final class UpdateHttp {
    interface Connections { HttpURLConnection open(URL url) throws IOException; }
    private final Connections connections;
    UpdateHttp(){this(url->(HttpURLConnection)url.openConnection());}
    UpdateHttp(Connections connections){this.connections=connections;}
    private HttpURLConnection open(String location,boolean api,BooleanSupplier valid) throws IOException {
        String next=location;
        for(int redirects=0;redirects<=5;redirects++){
            cancelled(valid);
            if(api?!UpdatePolicy.API.equals(next):!UpdatePolicy.downloadUrl(next,redirects>0))throw new IOException("Небезопасный адрес обновления");
            HttpURLConnection c=connections.open(new URL(next));
            try {
                c.setConnectTimeout(8000);c.setReadTimeout(15000);c.setInstanceFollowRedirects(false);c.setUseCaches(false);
                c.setRequestProperty("User-Agent","DM-Launcher updater");c.setRequestProperty("Accept-Encoding","identity");
                c.setRequestProperty("Accept",api?"application/vnd.github+json":"application/octet-stream");
                if(api)c.setRequestProperty("X-GitHub-Api-Version","2022-11-28");
                int code=c.getResponseCode();
                if(code==200)return c;
                if(!api&&(code==301||code==302||code==303||code==307||code==308)){
                    String target=c.getHeaderField("Location");if(target==null)throw new IOException("Нет адреса загрузки");next=new URL(new URL(next),target).toString();c.disconnect();continue;
                }
                if(code==403||code==429)throw new IOException("GitHub ограничил запросы. Попробуйте позже.");
                if(code==404)throw new IOException("Репозиторий или файл выпуска недоступен.");
                throw new IOException("GitHub недоступен (HTTP "+code+").");
            }catch(IOException|RuntimeException failure){c.disconnect();throw failure;}
        }
        throw new IOException("Слишком много перенаправлений GitHub");
    }
    String releases(BooleanSupplier valid) throws IOException {
        HttpURLConnection c=open(UpdatePolicy.API,true,valid);
        try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            if(c.getContentLengthLong()>1024*1024)throw new IOException("Список выпусков слишком большой");
            byte[] buffer=new byte[8192];int n;long until=System.nanoTime()+30_000_000_000L;
            while((n=in.read(buffer))!=-1){cancelled(valid);if(System.nanoTime()>until)throw new IOException("Проверка обновлений заняла слишком много времени");if(out.size()+n>1024*1024)throw new IOException("Список выпусков слишком большой");out.write(buffer,0,n);}
            return out.toString(StandardCharsets.UTF_8.name());
        }finally{c.disconnect();}
    }
    void download(UpdatePolicy.Asset asset,File part,BooleanSupplier valid,LongConsumer progress) throws Exception {
        if(!UpdatePolicy.downloadUrl(asset.url,false)||asset.sha256.isEmpty()||asset.size<=0||asset.size>UpdatePolicy.MAX_APK)throw new IOException("Некорректный APK выпуска");
        boolean complete=false;HttpURLConnection c=null;
        try {
            c=open(asset.url,false,valid);long declared=c.getContentLengthLong();
            if(declared>0&&declared!=asset.size)throw new IOException("Размер APK изменился");
            MessageDigest sha=MessageDigest.getInstance("SHA-256");long count=0,until=System.nanoTime()+600_000_000_000L;
            try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(part)){
                byte[] buffer=new byte[16384];int n;
                while((n=in.read(buffer))!=-1){cancelled(valid);if(System.nanoTime()>until)throw new IOException("Загрузка заняла слишком много времени");count+=n;if(count>asset.size||count>UpdatePolicy.MAX_APK)throw new IOException("APK превышает указанный размер");sha.update(buffer,0,n);out.write(buffer,0,n);progress.accept(count);}
                out.getFD().sync();
            }
            cancelled(valid);
            if(count!=asset.size||!hex(sha.digest()).equals(asset.sha256))throw new IOException("Контрольная сумма APK не совпала. Повторите проверку.");
            complete=true;
        }finally{if(c!=null)c.disconnect();if(!complete)part.delete();}
    }
    static void cancelled(BooleanSupplier valid) throws InterruptedIOException {if(Thread.currentThread().isInterrupted()||!valid.getAsBoolean())throw new InterruptedIOException("Операция отменена");}
    static String hex(byte[] bytes){StringBuilder out=new StringBuilder();for(byte b:bytes)out.append(String.format(Locale.ROOT,"%02x",b&255));return out.toString();}
}

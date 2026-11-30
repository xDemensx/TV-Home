package com.gathin.tvhome;

import android.content.Context;
import android.content.pm.*;
import android.os.Build;
import java.io.*;
import java.security.MessageDigest;
import java.util.*;

/** Verify private bytes and the installed public application's identity before sharing an APK. */
final class UpdateApkVerifier {
    static void verify(Context context,File file,UpdatePolicy.Release release,UpdatePolicy.Asset asset) throws Exception {
        if(file.length()!=asset.size)throw new IOException("Загруженный APK неполный");
        MessageDigest digest=MessageDigest.getInstance("SHA-256");
        try(InputStream in=new FileInputStream(file)){byte[] data=new byte[16384];int count;while((count=in.read(data))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();digest.update(data,0,count);}}
        if(!UpdateHttp.hex(digest.digest()).equals(asset.sha256))throw new IOException("Контрольная сумма APK не совпала");
        PackageManager pm=context.getPackageManager();int flags=Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES;
        PackageInfo current=pm.getPackageInfo(context.getPackageName(),flags),next=pm.getPackageArchiveInfo(file.getAbsolutePath(),flags);
        if(next==null||!context.getPackageName().equals(next.packageName))throw new IOException("APK не является обновлением DM Launcher");
        long currentCode=code(current),nextCode=code(next);
        if(nextCode<=currentCode||!UpdatePolicy.sameVersion(next.versionName,release.tag)||!UpdatePolicy.newer(next.versionName,current.versionName))throw new IOException("Версия внутри APK не соответствует новому выпуску");
        if(next.applicationInfo==null||next.applicationInfo.minSdkVersion>Build.VERSION.SDK_INT)throw new IOException("Обновление требует более новой версии Android");
        if(!UpdatePolicy.sameSigners(signers(current),signers(next)))throw new IOException("Подпись APK отличается от установленного DM Launcher");
    }
    private static long code(PackageInfo info){return Build.VERSION.SDK_INT>=28?info.getLongVersionCode():info.versionCode;}
    private static List<String> signers(PackageInfo info) throws Exception {
        Signature[] signatures=Build.VERSION.SDK_INT>=28?(info.signingInfo==null?null:info.signingInfo.getApkContentsSigners()):info.signatures;
        List<String> result=new ArrayList<>();if(signatures!=null)for(Signature signature:signatures)result.add(UpdateHttp.hex(MessageDigest.getInstance("SHA-256").digest(signature.toByteArray())));return result;
    }
}

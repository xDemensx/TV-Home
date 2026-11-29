package com.gathin.tvhome;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;
import java.io.*;import java.net.*;import java.nio.file.Files;import java.security.MessageDigest;import java.util.*;import java.util.concurrent.atomic.AtomicLong;
public class UpdateHttpTest {
 @Rule public TemporaryFolder folder=new TemporaryFolder();
 static final String URL=UpdatePolicy.REPOSITORY+"/releases/download/v0.2.0/TVHome-0.2.0.apk";
 static class Response extends HttpURLConnection {
  final int code;final byte[] body;long size;String location;boolean disconnected;
  Response(int code,byte[] body)throws Exception{super(new URL(URL));this.code=code;this.body=body;size=body.length;}
  public int getResponseCode(){return code;}public long getContentLengthLong(){return size;}public String getHeaderField(String name){return "Location".equals(name)?location:null;}public InputStream getInputStream(){return new ByteArrayInputStream(body);}public void connect(){}public boolean usingProxy(){return false;}public void disconnect(){disconnected=true;}
 }
 UpdatePolicy.Asset asset(byte[] data)throws Exception{return new UpdatePolicy.Asset("TVHome-0.2.0.apk",URL,"sha256:"+UpdateHttp.hex(MessageDigest.getInstance("SHA-256").digest(data)),data.length);}
 interface Checked{void run()throws Exception;}
 void fails(Checked task)throws Exception{try{task.run();fail("Expected rejection");}catch(IOException expected){}}
 @Test public void emptyRepositoryNeedsNoAuthentication()throws Exception{Response r=new Response(200,"[]".getBytes());assertEquals("[]",new UpdateHttp(u->r).releases(()->true));assertNull(r.getRequestProperty("Authorization"));assertFalse(r.getInstanceFollowRedirects());assertTrue(r.disconnected);}
 @Test public void metadataLimitWithOrWithoutDeclaredSize()throws Exception{for(boolean declared:new boolean[]{false,true}){Response r=new Response(200,new byte[1024*1024+1]);r.size=declared?r.body.length:-1;fails(()->new UpdateHttp(u->r).releases(()->true));assertTrue(r.disconnected);}}
 @Test public void httpErrorsAndApiRedirectsFailClosed()throws Exception{for(int code:new int[]{302,403,404,429,500}){Response r=new Response(code,new byte[0]);r.location="https://evil.example/a";fails(()->new UpdateHttp(u->r).releases(()->true));assertTrue(r.disconnected);}}
 @Test public void validBytesAndProgressMatch()throws Exception{byte[] data="APK fixture bytes".getBytes();Response r=new Response(200,data);File part=new File(folder.getRoot(),"update.part");AtomicLong progress=new AtomicLong();new UpdateHttp(u->r).download(asset(data),part,()->true,progress::set);assertArrayEquals(data,Files.readAllBytes(part.toPath()));assertEquals(data.length,progress.get());assertTrue(r.disconnected);}
 @Test public void githubCdnRedirectWorks()throws Exception{byte[] data="apk".getBytes();Response first=new Response(302,new byte[0]);first.location="https://release-assets.githubusercontent.com/asset?token=example";Response last=new Response(200,data);Queue<Response> queue=new ArrayDeque<>(Arrays.asList(first,last));new UpdateHttp(u->queue.remove()).download(asset(data),new File(folder.getRoot(),"cdn.part"),()->true,n->{});assertTrue(queue.isEmpty());assertTrue(first.disconnected);assertTrue(last.disconnected);}
 @Test public void unsafeRedirectIsNeverOpened()throws Exception{byte[] data="apk".getBytes();Response first=new Response(302,new byte[0]);first.location="http://evil.example/a.apk";AtomicLong opened=new AtomicLong();File part=new File(folder.getRoot(),"bad.part");fails(()->new UpdateHttp(u->{opened.incrementAndGet();return first;}).download(asset(data),part,()->true,n->{}));assertEquals(1,opened.get());assertFalse(part.exists());}
 @Test public void redirectLoopIsBounded()throws Exception{byte[] data="apk".getBytes();Response r=new Response(302,new byte[0]);r.location=URL;AtomicLong opened=new AtomicLong();fails(()->new UpdateHttp(u->{opened.incrementAndGet();return r;}).download(asset(data),new File(folder.getRoot(),"loop.part"),()->true,n->{}));assertEquals(6,opened.get());}
 @Test public void corruptTruncatedAndOverlongFilesAreDeleted()throws Exception{byte[] data="expected apk".getBytes();for(byte[] other:new byte[][]{"bad data apk".getBytes(),"exp".getBytes(),"a different long apk".getBytes()}){Response r=new Response(200,other);r.size=-1;File part=new File(folder.getRoot(),"corrupt.part");fails(()->new UpdateHttp(u->r).download(asset(data),part,()->true,n->{}));assertFalse(part.exists());}}
 @Test public void cancellationRemovesPartialFile()throws Exception{byte[] data=new byte[20000];Response r=new Response(200,data);File part=new File(folder.getRoot(),"cancel.part");AtomicLong progress=new AtomicLong();fails(()->new UpdateHttp(u->r).download(asset(data),part,()->progress.get()==0,progress::set));assertFalse(part.exists());}
 @Test public void declaredAssetSizeMismatchIsRejected()throws Exception{byte[] data="apk".getBytes();Response r=new Response(200,data);r.size++;File part=new File(folder.getRoot(),"size.part");fails(()->new UpdateHttp(u->r).download(asset(data),part,()->true,n->{}));assertFalse(part.exists());}
}

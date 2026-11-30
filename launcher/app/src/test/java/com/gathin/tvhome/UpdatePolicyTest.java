package com.gathin.tvhome;
import org.junit.Test;
import static org.junit.Assert.*;
import java.util.*;
public class UpdatePolicyTest {
 private static final String SHA="sha256:"+String.join("",Collections.nCopies(64,"a"));
 private UpdatePolicy.Asset apk(String tag){return apk(tag,"TVHome-");}
 private UpdatePolicy.Asset apk(String tag,String prefix){String name=prefix+tag+".apk";return new UpdatePolicy.Asset(name,UpdatePolicy.REPOSITORY+"/releases/download/v"+tag+"/"+name,SHA,12345);}
 private UpdatePolicy.Release release(String tag,boolean draft,boolean beta){return new UpdatePolicy.Release(tag,draft,beta,Collections.singletonList(apk(tag)));}
 @Test public void versionsHaveNumericBetaAndStableOrdering(){assertTrue(UpdatePolicy.newer("v0.1.0-beta10","0.1.0-beta02"));assertTrue(UpdatePolicy.newer("0.1.0-beta2","0.1.0-beta01"));assertTrue(UpdatePolicy.newer("0.1.0-rc1","0.1.0-beta99"));assertTrue(UpdatePolicy.newer("0.1.0","0.1.0-rc99"));assertTrue(UpdatePolicy.newer("0.2.0-alpha1","0.1.0"));assertFalse(UpdatePolicy.newer("0.1.0-beta99","0.1.0"));assertFalse(UpdatePolicy.newer("0.1.0-beta01","0.1.0-beta01"));}
 @Test public void rejectsAmbiguousTags(){for(String value:new String[]{"latest","beta2","0.1","0.1.0-other","0.1.0-beta999999999","0.1.0;command"," 0.1.0","0.1.0/../../"})assertNull(value,UpdatePolicy.version(value));assertFalse(UpdatePolicy.newer("1.0.0",null));}
 @Test public void recognizesDottedAndExistingBetaNaming(){assertTrue(UpdatePolicy.sameVersion("v0.1.0-beta02","0.1.0-beta.2"));assertFalse(UpdatePolicy.sameVersion("0.1.0-beta2","0.1.0"));}
 @Test public void emptyAndCurrentListsHaveNoUpdate(){assertNull(UpdatePolicy.newest(Collections.emptyList(),"0.1.0-beta01"));assertNull(UpdatePolicy.newest(Arrays.asList(release("0.1.0-beta01",false,true),release("0.0.9",false,false)),"0.1.0-beta01"));}
 @Test public void prereleasesIncludedDraftsIgnoredAndApiOrderIrrelevant(){UpdatePolicy.Release beta=release("0.1.0-beta02",false,true);assertSame(beta,UpdatePolicy.newest(Arrays.asList(release("9.0.0",true,false),beta),"0.1.0-beta01"));UpdatePolicy.Release stable=release("0.2.0",false,false);assertSame(stable,UpdatePolicy.newest(Arrays.asList(stable,beta,release("0.1.0",false,false)),"0.1.0-beta01"));}
 @Test public void newestWithoutApkIsVisibleAsPending(){UpdatePolicy.Release r=new UpdatePolicy.Release("0.2.0",false,false,Collections.emptyList());assertSame(r,UpdatePolicy.newest(Arrays.asList(r,release("0.1.0-beta02",false,true)),"0.1.0-beta01"));assertNull(r.apk());}
 @Test public void releaseNotesBelongToSelectedReleaseWithoutChangingSelectionOrApk(){
  UpdatePolicy.Asset asset=apk("0.1.0-beta11","DM-Launcher-");
  UpdatePolicy.Release next=new UpdatePolicy.Release("v0.1.0-beta11",false,true,Collections.singletonList(asset),"## Новое\n- **Погода**");
  UpdatePolicy.Release older=new UpdatePolicy.Release("v0.1.0-beta10",false,true,Collections.singletonList(apk("0.1.0-beta10")),"Старые изменения");
  UpdatePolicy.Release draft=new UpdatePolicy.Release("9.0.0",true,false,Collections.emptyList(),"Не опубликовано");
  UpdatePolicy.Release selected=UpdatePolicy.newest(Arrays.asList(older,draft,next),"0.1.0-beta09");
  assertSame(next,selected);assertSame(asset,selected.apk());assertEquals("Новое\n• Погода",selected.notes);
  assertNull(UpdatePolicy.newest(Arrays.asList(older,next),"0.1.0-beta11"));
 }
 @Test public void oldReleaseConstructorAndMissingDescriptionsHaveEmptyNotes(){
  assertEquals("",release("0.1.0-beta10",false,true).notes);
  assertEquals("",new UpdatePolicy.Release("0.1.0-beta11",false,true,Collections.emptyList(),null).notes);
  UpdatePolicy.Release pending=new UpdatePolicy.Release("0.1.0-beta11",false,true,Collections.emptyList(),"Исправления уже описаны");
  assertNull(pending.apk());assertEquals("Исправления уже описаны",pending.notes);
 }
 @Test public void requiresProjectApkNameDigestAndBoundedSize(){UpdatePolicy.Asset good=apk("0.1.0-beta02");assertTrue(good.usable("v0.1.0-beta02"));for(UpdatePolicy.Asset a:Arrays.asList(new UpdatePolicy.Asset("debug.apk",good.url,SHA,10),new UpdatePolicy.Asset(good.name,good.url,"",10),new UpdatePolicy.Asset(good.name,good.url,SHA,UpdatePolicy.MAX_APK+1),new UpdatePolicy.Asset(good.name,good.url,SHA,0)))assertFalse(a.usable("0.1.0-beta02"));for(String s:new String[]{"sha1:abc","sha256:abc",null,SHA+"x"})assertEquals("",UpdatePolicy.digest(s));}
 @Test public void acceptsBrandedApkAndKeepsLegacyOnlyReleasesUsable(){
  String tag="0.1.0-beta10";UpdatePolicy.Asset branded=apk(tag,"DM-Launcher-"),legacy=apk(tag);
  assertTrue(branded.usable(tag));assertTrue(branded.usable("v"+tag));
  assertSame(branded,new UpdatePolicy.Release("v"+tag,false,true,Collections.singletonList(branded)).apk());
  assertSame(legacy,new UpdatePolicy.Release("v"+tag,false,true,Collections.singletonList(legacy)).apk());
 }
 @Test public void brandedApkWinsRegardlessOfApiAssetOrderOrOtherValidDigest(){
  String tag="0.1.0-beta10";UpdatePolicy.Asset branded=apk(tag,"DM-Launcher-"),old=apk(tag);
  UpdatePolicy.Asset legacy=new UpdatePolicy.Asset(old.name,old.url,"sha256:"+String.join("",Collections.nCopies(64,"b")),old.size);
  assertSame(branded,new UpdatePolicy.Release("v"+tag,false,true,Arrays.asList(legacy,branded)).apk());
  assertSame(branded,new UpdatePolicy.Release("v"+tag,false,true,Arrays.asList(branded,legacy)).apk());
 }
 @Test public void invalidBrandedMetadataFallsBackOnlyToUsableLegacy(){
  String tag="0.1.0-beta10";UpdatePolicy.Asset branded=apk(tag,"DM-Launcher-"),legacy=apk(tag);
  for(UpdatePolicy.Asset invalid:Arrays.asList(
    new UpdatePolicy.Asset(branded.name,branded.url,"",branded.size),
    new UpdatePolicy.Asset(branded.name,branded.url,"sha1:abc",branded.size),
    new UpdatePolicy.Asset(branded.name,branded.url,SHA,0),
    new UpdatePolicy.Asset(branded.name,branded.url,SHA,UpdatePolicy.MAX_APK+1),
    new UpdatePolicy.Asset(branded.name,branded.url.replace("https:","http:"),SHA,branded.size),
    new UpdatePolicy.Asset(branded.name,branded.url.replace("xDemensx/TV-Home","other/TV-Home"),SHA,branded.size),
    new UpdatePolicy.Asset(branded.name,branded.url.replace("TV-Home/releases","DM-Launcher/releases"),SHA,branded.size))){
   assertFalse(invalid.usable("v"+tag));
   assertSame(legacy,new UpdatePolicy.Release("v"+tag,false,true,Arrays.asList(invalid,legacy)).apk());
   assertSame(legacy,new UpdatePolicy.Release("v"+tag,false,true,Arrays.asList(legacy,invalid)).apk());
  }
 }
 @Test public void brandedNamesRejectLookalikesSuffixesAndWrongVersions(){
  String tag="0.1.0-beta10";UpdatePolicy.Asset good=apk(tag,"DM-Launcher-");
  for(String name:new String[]{"DMLauncher-"+tag+".apk","DM_Launcher-"+tag+".apk","DM Launcher-"+tag+".apk","dm-launcher-"+tag+".apk","DM-Launcher-v"+tag+".apk","DM-Launcher-0.1.0-beta09.apk","DM-Launcher-"+tag+"-debug.apk",good.name+".zip",good.name+".apk","../"+good.name})
   assertFalse(name,new UpdatePolicy.Asset(name,good.url,SHA,good.size).usable("v"+tag));
 }
 @Test public void unusableLegacyCannotRescueInvalidBrandedApk(){
  String tag="0.1.0-beta10";UpdatePolicy.Asset branded=apk(tag,"DM-Launcher-"),legacy=apk(tag);
  UpdatePolicy.Asset invalidBranded=new UpdatePolicy.Asset(branded.name,branded.url,"",branded.size);
  UpdatePolicy.Asset invalidLegacy=new UpdatePolicy.Asset(legacy.name,legacy.url.replace("github.com/","github.com.evil/"),SHA,legacy.size);
  assertNull(new UpdatePolicy.Release("v"+tag,false,true,Arrays.asList(invalidBranded,invalidLegacy)).apk());
 }
 @Test public void initialDownloadRequiresOurHttpsReleasePath(){assertTrue(UpdatePolicy.downloadUrl(apk("0.1.0-beta02").url,false));for(String s:new String[]{"http://github.com/xDemensx/TV-Home/releases/download/a/a.apk","https://github.com/other/TV-Home/releases/download/a/a.apk","https://github.com.evil/xDemensx/TV-Home/releases/download/a/a.apk","https://github.com@evil.example/a.apk","https://user:password@github.com/xDemensx/TV-Home/releases/download/a/a.apk","https://github.com:444/xDemensx/TV-Home/releases/download/a/a.apk","https://github.com/xDemensx/TV-Home/releases/download/../a.apk","https://github.com/xDemensx/TV-Home/releases/download/%2e%2e/a.apk","https://release-assets.githubusercontent.com/a"})assertFalse(s,UpdatePolicy.downloadUrl(s,false));}
 @Test public void onlyGithubCdnRedirectsAllowed(){assertTrue(UpdatePolicy.downloadUrl("https://release-assets.githubusercontent.com/a?signature=example",true));assertTrue(UpdatePolicy.downloadUrl("https://objects.githubusercontent.com/a",true));for(String s:new String[]{"https://evil.example/a","http://objects.githubusercontent.com/a","https://objects.githubusercontent.com.evil/a","file:///a","https://objects.githubusercontent.com/a#fragment"})assertFalse(s,UpdatePolicy.downloadUrl(s,true));}
 @Test public void signerSetsMustMatchAndNotBeEmpty(){assertTrue(UpdatePolicy.sameSigners(Arrays.asList("a","b"),Arrays.asList("b","a")));assertFalse(UpdatePolicy.sameSigners(Collections.emptyList(),Collections.emptyList()));assertFalse(UpdatePolicy.sameSigners(Arrays.asList("public"),Arrays.asList("personal")));assertFalse(UpdatePolicy.sameSigners(Arrays.asList("a","b"),Arrays.asList("a")));}
}

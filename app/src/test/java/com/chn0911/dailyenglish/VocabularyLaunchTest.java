package com.chn0911.dailyenglish;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import org.json.JSONObject;
import org.json.JSONArray;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.android.controller.ActivityController;
import java.nio.file.Files;
import java.io.File;
import java.io.InputStream;
import java.util.concurrent.TimeUnit;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
@RunWith(RobolectricTestRunner.class)
@Config(sdk={34,35})
@LooperMode(LooperMode.Mode.PAUSED)
public class VocabularyLaunchTest {
 private View exact(View view,String text) {
  if(view instanceof TextView && ((TextView)view).getText().toString().equals(text))return view;
  if(view instanceof ViewGroup){
   ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++){View match=exact(group.getChildAt(i),text);if(match!=null)return match;}
  }
  return null;
 }
 private boolean contains(View view,String text) {
  if(view instanceof TextView && ((TextView)view).getText().toString().contains(text))return true;
  if(view instanceof ViewGroup){
   ViewGroup group=(ViewGroup)view;for(int i=0;i<group.getChildCount();i++)if(contains(group.getChildAt(i),text))return true;
  }
  return false;
 }
 @Test public void opensDay001FromCachedArchive() throws Exception {
  Context c=RuntimeEnvironment.getApplication();
  byte[] json;try(InputStream i=getClass().getResourceAsStream("/day001.json")) {json=i.readAllBytes();}
  String stem="2026/12/2026-12-26/Day001_Exchanging_faulty_earbuds/Day001_2026-12-26";
  JSONArray tree=new JSONArray();String sha="1111111111111111111111111111111111111111";
  for(Lesson.Kind kind:Lesson.Kind.values())tree.put(new JSONObject().put("path",stem+kind.suffix).put("type","blob").put("mode","100644").put("sha",sha).put("size",kind==Lesson.Kind.VOCABULARY_JSON?json.length:100));
  Files.write(new File(c.getFilesDir(),"catalog.json").toPath(),new JSONObject().put("tree",tree).put("assetSchema",2).toString().getBytes());
  Files.write(new File(c.getCacheDir(),sha+Lesson.Kind.VOCABULARY_JSON.suffix).toPath(),json);
  ActivityController<MainActivity> home=Robolectric.buildActivity(MainActivity.class).setup();
  shadowOf(Looper.getMainLooper()).idle();
  GitHubRepository.SYNC.submit(()->{}).get(10,TimeUnit.SECONDS);
  shadowOf(Looper.getMainLooper()).idle();
  View tab=exact(home.get().getWindow().getDecorView(),"단어장"); assertNotNull(tab); tab.performClick();
  View dayRow=exact(home.get().getWindow().getDecorView(),"Day 001  ·  20개 어휘");assertNotNull(dayRow);
  View click=(View)dayRow.getParent().getParent(); assertTrue(click.performClick());
  Intent intent=shadowOf(home.get()).getNextStartedActivity();
  assertNotNull(intent); assertEquals(VocabularyActivity.class.getName(), intent.getComponent().getClassName());
  assertEquals(1,intent.getIntExtra(VocabularyActivity.EXTRA_DAY,-1));
  home.pause();
  ActivityController<VocabularyActivity> controller=Robolectric.buildActivity(VocabularyActivity.class,intent).setup();
  GitHubRepository.SYNC.submit(()->{}).get(10,TimeUnit.SECONDS);
  shadowOf(Looper.getMainLooper()).idle();
  assertTrue(contains(controller.get().getWindow().getDecorView(),"defective"));
  assertTrue(contains(controller.get().getWindow().getDecorView(),"오늘의 단어장"));
  View hide=exact(controller.get().getWindow().getDecorView(),"뜻 가리기");assertNotNull(hide);assertTrue(hide.performClick());
  assertNotNull(exact(controller.get().getWindow().getDecorView(),"뜻 표시"));
  controller.pause().stop().destroy();
  home.resume(); shadowOf(Looper.getMainLooper()).idle();
  home.pause().stop().destroy();
 }
}

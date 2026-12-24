package com.hashem.sms;
import android.app.Application;
import android.content.ComponentCallbacks2;
public final class HashemSmsApp extends Application {
 @Override public void onCreate(){super.onCreate();
  registerActivityLifecycleCallbacks(new HashemUi(this));NotificationHelper.createChannel(this);
  // Preserve legacy SMS-control records and keep their original preferences intact.
  LegacySmsControlDataMigration.run(this);
  // Expire only pending sponsor grants.
  SponsorService.expirePending(this);
 }
 @Override public void onTrimMemory(int level){
  super.onTrimMemory(level);
  // Only UI-hidden/background trim signals mean the user left the app.
  // Low-memory callbacks can arrive while the app is still visible.
  if(level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN){
   AppLockController.lockForBackground(this);
  }
 }
}

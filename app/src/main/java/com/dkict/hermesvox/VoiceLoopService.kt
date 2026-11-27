package com.dkict.hermesvox

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager

class VoiceLoopService : Service() {
 private var wakeLock: PowerManager.WakeLock? = null

 override fun onBind(intent: Intent?): IBinder? = null

 override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
  val channelId = "hermes_vox_live"
  val mgr = getSystemService(NotificationManager::class.java)
  if (mgr.getNotificationChannel(channelId) == null) {
   mgr.createNotificationChannel(
    NotificationChannel(channelId, "Hermes Vox spraak", NotificationManager.IMPORTANCE_LOW)
   )
  }
  val openIntent = PendingIntent.getActivity(
   this,
   0,
   Intent(this, MainActivity::class.java),
   PendingIntent.FLAG_IMMUTABLE
  )
  val notification = Notification.Builder(this, channelId)
   .setContentTitle("Hermes Vox luistert lokaal")
   .setContentText("Zeg \"Hermes\" om te beginnen of \"Stop\" tijdens voorlezen.")
   .setSmallIcon(android.R.drawable.ic_btn_speak_now)
   .setContentIntent(openIntent)
   .setOngoing(true)
   .build()
  if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
   startForeground(
    101,
    notification,
    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
   )
  } else {
   startForeground(101, notification)
  }
  if (wakeLock == null) {
   val pm = getSystemService(PowerManager::class.java)
   wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "HermesVox::VoiceLoop")?.apply {
    setReferenceCounted(false)
    acquire(4 * 60 * 60 * 1000L)
   }
  }
  return START_STICKY
 }

 override fun onDestroy() {
  try {
   if (wakeLock?.isHeld == true) wakeLock?.release()
  } catch (_: Exception) {}
  wakeLock = null
  super.onDestroy()
 }
}

package com.speedlimithud.app.service

import android.annotation.SuppressLint
import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.media.AudioManager
import android.media.ToneGenerator
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.*
import androidx.core.app.NotificationCompat
import com.google.android.gms.location.*
import com.speedlimithud.app.R
import com.speedlimithud.app.SpeedLimitApp
import com.speedlimithud.app.domain.engine.*
import com.speedlimithud.app.domain.model.GpsSample
import com.speedlimithud.app.domain.model.HudConfig
import com.speedlimithud.app.domain.model.SpeedAlertState
import com.speedlimithud.app.ui.MainActivity
import kotlinx.coroutines.*

class SpeedLimitHudService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var fusedClient: FusedLocationProviderClient
    private lateinit var overlayManager: HudOverlayManager
    private lateinit var preferences: com.speedlimithud.app.data.local.PreferencesManager
    private lateinit var repository: com.speedlimithud.app.data.repository.SpeedLimitRepository

    private val gpsFilter = GpsSpeedFilter()
    private val mapMatcher = MapMatcher()
    private val alertEngine = OverspeedAlertEngine()

    private var config: HudConfig = HudConfig()
    private var locationCallback: LocationCallback? = null
    private var currentIntervalMs: Long = INTERVAL_MOVING_MS
    private var toneGenerator: ToneGenerator? = null
    private var vibrator: Vibrator? = null
    private var resolveJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        val app = application as SpeedLimitApp
        preferences = app.preferences
        repository = app.repository
        config = preferences.loadConfig()

        fusedClient = LocationServices.getFusedLocationProviderClient(this)
        overlayManager = HudOverlayManager(this, preferences) {
            stopSelf()
        }

        vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
            vm.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }

        createNotificationChannels()
        try {
            toneGenerator = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 85)
        } catch (_: Exception) {
        }

        serviceScope.launch(Dispatchers.IO) {
            repository.pruneOldCache()
            val count = repository.getCachedSegmentCount()
            val signs = repository.getVerifiedSignCount()
            HudSessionState.update {
                it.copy(cachedSegmentsCount = count, verifiedSignsCount = signs)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RELOAD_CONFIG -> {
                config = preferences.loadConfig()
                overlayManager.applyConfig(config)
                HudSessionState.update {
                    it.copy(vehicleType = config.vehicleType, areaMode = config.areaMode)
                }
                restartLocationUpdates(if (config.batterySaverEnabled) INTERVAL_SAVER_MS else INTERVAL_MOVING_MS)
                return START_STICKY
            }
        }

        if (!startForegroundSafely()) {
            stopSelf()
            return START_NOT_STICKY
        }

        val shown = overlayManager.show()
        HudSessionState.update {
            it.copy(
                isServiceRunning = true,
                isHudVisible = shown,
                vehicleType = config.vehicleType,
                areaMode = config.areaMode,
                gpsStatusText = if (shown) "Đang chờ tín hiệu GPS..." else "Không mở được cửa sổ nổi"
            )
        }

        startLocationUpdates(if (config.batterySaverEnabled) INTERVAL_SAVER_MS else INTERVAL_MOVING_MS)
        return START_STICKY
    }

    private fun startForegroundSafely(): Boolean {
        val notification = buildServiceNotification("Đang theo dõi tốc độ...", null)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    @SuppressLint("MissingPermission")
    private fun startLocationUpdates(intervalMs: Long) {
        currentIntervalMs = intervalMs
        val priority = if (config.batterySaverEnabled) {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        } else {
            Priority.PRIORITY_HIGH_ACCURACY
        }

        val request = LocationRequest.Builder(priority, intervalMs)
            .setMinUpdateIntervalMillis(intervalMs.coerceAtLeast(1000L))
            .setWaitForAccurateLocation(false)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                onNewLocation(loc)
            }
        }
        locationCallback = callback
        try {
            fusedClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
        } catch (_: SecurityException) {
            HudSessionState.update { it.copy(gpsStatusText = "Chưa có quyền vị trí") }
        }
    }

    private fun restartLocationUpdates(newIntervalMs: Long) {
        if (newIntervalMs == currentIntervalMs && locationCallback != null) return
        locationCallback?.let { fusedClient.removeLocationUpdates(it) }
        locationCallback = null
        startLocationUpdates(newIntervalMs)
    }

    private fun onNewLocation(location: Location) {
        val sample = gpsFilter.process(location)

        val desiredInterval = when {
            config.batterySaverEnabled -> INTERVAL_SAVER_MS
            sample.isMoving -> INTERVAL_MOVING_MS
            else -> INTERVAL_STOPPED_MS
        }
        if (desiredInterval != currentIntervalMs) {
            restartLocationUpdates(desiredInterval)
        }

        val currentSpeedInt = sample.smoothedSpeedKmh.toInt()
        val statusText = "GPS ±${sample.accuracyMeters.toInt()}m" + if (sample.isMoving) "" else " (Đang dừng)"
        HudSessionState.update {
            it.copy(
                currentSpeedKmh = currentSpeedInt,
                gpsAccuracyMeters = sample.accuracyMeters,
                gpsStatusText = statusText,
                lastUpdatedMs = sample.timestampMs
            )
        }

        resolveJob?.cancel()
        resolveJob = serviceScope.launch {
            resolveAndAlert(sample, currentSpeedInt)
        }
    }

    private suspend fun resolveAndAlert(sample: GpsSample, currentSpeedInt: Int) {
        val hasNet = hasInternetConnection()
        val nearby = repository.getNearbyRoadsAndStatus(sample.latitude, sample.longitude, hasNet)
        val verifiedSigns = repository.getNearbyVerifiedSigns(sample.latitude, sample.longitude)

        val match = mapMatcher.match(sample, nearby.segments)
        val resolved = SpeedLimitResolver.resolve(
            sample = sample,
            match = match,
            verifiedSigns = verifiedSigns,
            vehicleType = config.vehicleType,
            areaMode = config.areaMode,
            inferredTileUrban = nearby.inferredTileUrban
        )
        val eval = alertEngine.evaluate(currentSpeedInt, resolved.speedLimitKmh, config)

        val cachedCount = repository.getCachedSegmentCount()
        val signsCount = repository.getVerifiedSignCount()

        HudSessionState.update {
            it.copy(
                speedLimit = resolved,
                alertState = eval.state,
                dataStatus = nearby.status,
                cachedSegmentsCount = cachedCount,
                verifiedSignsCount = signsCount
            )
        }

        overlayManager.render(HudSessionState.state.value)
        updateNotification(currentSpeedInt, resolved.speedLimitKmh, eval.state)

        if (eval.shouldTriggerSoundOrVibrate) {
            triggerOverspeedFeedback(currentSpeedInt, resolved.speedLimitKmh ?: 0)
        }
    }

    private fun triggerOverspeedFeedback(currentSpeed: Int, limit: Int) {
        if (config.soundEnabled) {
            try {
                toneGenerator?.startTone(ToneGenerator.TONE_PROP_BEEP2, 350)
            } catch (_: Exception) {
            }
        }
        if (config.vibrationEnabled) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(
                        VibrationEffect.createWaveform(longArrayOf(0, 180, 90, 180), -1)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(300)
                }
            } catch (_: Exception) {
            }
        }

        val alertNotif = NotificationCompat.Builder(this, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_speed_alert)
            .setContentTitle("Vượt tốc độ cho phép!")
            .setContentText("Hiện tại $currentSpeed km/h — Giới hạn $limit km/h")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setTimeoutAfter(4000)
            .build()

        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(ALERT_NOTIFICATION_ID, alertNotif)
    }

    private fun updateNotification(speed: Int, limit: Int?, state: SpeedAlertState) {
        val limitText = limit?.let { "$it km/h" } ?: "Chưa rõ"
        val prefix = if (state == SpeedAlertState.OVERSPEED) "⚠ " else ""
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildServiceNotification("${prefix}Tốc độ: $speed km/h | Giới hạn: $limitText", limit))
    }

    private fun buildServiceNotification(text: String, limit: Int?): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopIntent = PendingIntent.getService(
            this, 1,
            Intent(this, SpeedLimitHudService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_speed_sign_small)
            .setContentTitle(if (limit != null) "SpeedLimit HUD — Giới hạn $limit km/h" else "SpeedLimit HUD đang chạy")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openIntent)
            .addAction(R.drawable.ic_close, "Tắt HUD", stopIntent)
            .build()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val serviceChannel = NotificationChannel(
                CHANNEL_SERVICE,
                "SpeedLimit HUD Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Thông báo thường trực khi HUD đang hoạt động"
            }
            val alertChannel = NotificationChannel(
                CHANNEL_ALERTS,
                "Cảnh báo vượt tốc độ",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Phát cảnh báo khi vượt tốc độ giới hạn"
            }
            nm.createNotificationChannel(serviceChannel)
            nm.createNotificationChannel(alertChannel)
        }
    }

    private fun hasInternetConnection(): Boolean {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    override fun onDestroy() {
        resolveJob?.cancel()
        locationCallback?.let { fusedClient.removeLocationUpdates(it) }
        overlayManager.hide()
        toneGenerator?.release()
        serviceScope.cancel()
        gpsFilter.reset()
        mapMatcher.reset()
        alertEngine.reset()
        HudSessionState.resetServiceFlags()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.speedlimithud.app.ACTION_START"
        const val ACTION_STOP = "com.speedlimithud.app.ACTION_STOP"
        const val ACTION_RELOAD_CONFIG = "com.speedlimithud.app.ACTION_RELOAD_CONFIG"

        private const val CHANNEL_SERVICE = "hud_service_channel"
        private const val CHANNEL_ALERTS = "hud_alerts_channel"
        private const val NOTIFICATION_ID = 1001
        private const val ALERT_NOTIFICATION_ID = 1002

        private const val INTERVAL_MOVING_MS = 1_500L
        private const val INTERVAL_STOPPED_MS = 6_000L
        private const val INTERVAL_SAVER_MS = 3_500L
    }
}

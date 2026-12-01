package com.os73.dosos73

import android.app.NotificationManager
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.PersistableBundle
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One OS-owned eligibility reminder. It never starts a transfer from the background. */
internal object DeferredTransferScheduler {
    internal const val JOB_ID = 7301
    internal const val NOTIFICATION_ID = 75
    internal const val TASK_ID = "taskId"
    private const val REQUEST_ID = "requestId"
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private fun prefs(context: Context) = context.getSharedPreferences("deferred-transfer", Context.MODE_PRIVATE)

    // Lock order is scheduler -> queue. Queue callers invoke refresh only after releasing
    // their own lock. The marker contains no source/destination/title or credentials.
    suspend fun defer(context: Context): Boolean = update(context, arm = true)
    suspend fun refresh(context: Context): Boolean = update(context, arm = false)

    fun policyChanged(context: Context) {
        val application = context.applicationContext
        scope.launch { refresh(application) }
    }

    suspend fun userStarted(context: Context) = withContext(Dispatchers.IO) {
        lock.withLock {
            check(prefs(context).edit().putBoolean("armed", false).remove("deliveredTaskId").commit())
            context.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
            context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        }
    }

    private suspend fun update(context: Context, arm: Boolean): Boolean = withContext(Dispatchers.IO) {
        try {
            lock.withLock {
                val scheduler = context.getSystemService(JobScheduler::class.java)
                val candidate = DownloadQueue.deferredCandidate(context)
                val now = System.currentTimeMillis()
                val armed = arm || prefs(context).getBoolean("armed", false)
                if (candidate == null || (!armed && candidate.notBefore <= now)) {
                    scheduler.cancel(JOB_ID)
                    if (candidate == null || prefs(context).getString("deliveredTaskId", null) != candidate.id) {
                        check(prefs(context).edit().putBoolean("armed", false).remove("deliveredTaskId").commit())
                        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
                    }
                    return@withLock true
                }
                val requestId = java.util.UUID.randomUUID().toString()
                check(prefs(context).edit().putBoolean("armed", true).putString(REQUEST_ID, requestId).commit())
                context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
                val request = NetworkRequest.Builder()
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .apply {
                        if (NetworkSettings.wifiOnly(context)) addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                        if (NetworkSettings.unmeteredOnly(context)) addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                    }.build()
                val info = JobInfo.Builder(JOB_ID, ComponentName(context, DeferredTransferJobService::class.java))
                    .apply { if (candidate.localSource == null) setRequiredNetwork(request) }
                    .setPersisted(true)
                    .setMinimumLatency((candidate.notBefore - now).coerceAtLeast(0))
                    .setBackoffCriteria(30_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                    .setExtras(PersistableBundle().apply {
                        putString(TASK_ID, candidate.id)
                        putString(REQUEST_ID, requestId)
                    })
                    .build()
                // Same ID replaces the earlier request; no periodic work or override deadline.
                scheduler.schedule(info) == JobScheduler.RESULT_SUCCESS
            }
        } catch (error: CancellationException) { throw error }
        catch (_: Exception) {
            Diagnostics.event(Stage.TRANSFER, "deferred_wakeup_unavailable")
            false // Queue/lease remains authoritative and available for explicit in-app resume.
        }
    }

    internal suspend fun notifyReady(context: Context, params: JobParameters): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            val candidate = DownloadQueue.deferredCandidate(context) ?: return@withLock false
            // Re-evaluate priority/eligibility now: OS batching may have made a higher
            // priority task eligible since scheduling. Reject only replaced requests.
            if (!prefs(context).getBoolean("armed", false) ||
                prefs(context).getString(REQUEST_ID, null) != params.extras.getString(REQUEST_ID))
                return@withLock false
            if (candidate.notBefore > System.currentTimeMillis() ||
                (candidate.localSource == null && !NetworkSettings.permitted(context, params.network)))
                return@withLock true // System backoff/constraints handle a changed clock/network.
            val manager = context.getSystemService(NotificationManager::class.java)
            // Same channel and app language as the other download notifications (a job's
            // context carries the system locale, not the in-app choice).
            DownloadNotifications.createChannels(context)
            val text = DososLocale.wrap(context)
            val open = AppEntry.pendingIntent(context, AppEntry.PAGE_DOWNLOADS, JOB_ID)
            val notification = NotificationCompat.Builder(context, DownloadNotifications.CHANNEL_PROGRESS)
                .setSmallIcon(R.drawable.ic_download)
                .setContentTitle(text.getString(R.string.start_queue))
                .setContentText(candidate.analysis.title)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setPublicVersion(DownloadNotifications.publicVersion(text, DownloadNotifications.CHANNEL_PROGRESS,
                    text.getString(R.string.start_queue)))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setOnlyAlertOnce(true)
                // Bring the app foreground first, also resetting an exhausted Android35
                // dataSync budget. The visible UI owns starting/resuming the service.
                .addAction(0, text.getString(R.string.resume), open)
                .build()
            // If Android blocks the reminder, end this one-shot job without recording delivery.
            // The queue remains authoritative and the Downloads page displays readiness directly.
            val delivered = manager.areNotificationsEnabled() &&
                manager.getNotificationChannel(DownloadNotifications.CHANNEL_PROGRESS)?.importance !=
                    NotificationManager.IMPORTANCE_NONE &&
                try {
                    manager.notify(NOTIFICATION_ID, notification)
                    true
                } catch (_: SecurityException) {
                    false
                }
            check(prefs(context).edit().putBoolean("armed", false).apply {
                if (delivered) putString("deliveredTaskId", candidate.id) else remove("deliveredTaskId")
            }.commit())
            false
        }
    }
}

/** Short disk/policy/notification work only; JobScheduler does not grant an FGS-start exemption. */
class DeferredTransferJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var work: Job? = null

    override fun onStartJob(params: JobParameters): Boolean {
        work = scope.launch {
            val retry = try { DeferredTransferScheduler.notifyReady(this@DeferredTransferJobService, params) }
            catch (error: CancellationException) { throw error }
            catch (_: Exception) { false }
            jobFinished(params, retry)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        work?.cancel()
        return true // System constraint/stop backoff; never an application polling loop.
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}

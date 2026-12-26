package com.streambox.tv.data.remote

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request

data class RemoteAppConfig(
    @SerializedName("latest_version_code") val latestVersionCode: Int = 1,
    @SerializedName("latest_version_name") val latestVersionName: String = "1.0.0",
    @SerializedName("apk_url") val apkUrl: String = "",
    @SerializedName("force_update") val forceUpdate: Boolean = false,
    @SerializedName("changelog") val changelog: String = "",
    @SerializedName("default_server_url") val defaultServerUrl: String = "",
    @SerializedName("backup_server_url") val backupServerUrl: String = "",
    @SerializedName("notice") val notice: String = ""
)

object RemoteConfigManager {
    private const val PREFS_NAME = "pm_canais_remote"
    private const val KEY_CONFIG_URL = "remote_config_url"
    private const val KEY_BACKUP_SERVER_URL = "backup_server_url"

    // URL padrão do seu repositório no GitHub onde ficará o config.json
    const val DEFAULT_CONFIG_URL = "https://raw.githubusercontent.com/tah035825-cloud/pm-canais-app/main/config.json"

    private val gson = Gson()

    fun getConfigUrl(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_CONFIG_URL, DEFAULT_CONFIG_URL) ?: DEFAULT_CONFIG_URL
    }

    fun setConfigUrl(context: Context, url: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_CONFIG_URL, url.trim()).apply()
    }

    fun getBackupServerUrl(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_BACKUP_SERVER_URL, "") ?: ""
    }

    fun setBackupServerUrl(context: Context, url: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_BACKUP_SERVER_URL, url.trim().trimEnd('/')).apply()
    }

    fun buildFallbackStreamUrl(streamUrl: String, primaryBase: String, backupBase: String): String? {
        val p = primaryBase.trim().trimEnd('/')
        val b = backupBase.trim().trimEnd('/')
        if (p.isBlank() || b.isBlank() || p.equals(b, ignoreCase = true)) return null
        return if (streamUrl.startsWith(p, ignoreCase = true)) {
            b + streamUrl.substring(p.length)
        } else {
            null
        }
    }

    suspend fun fetchConfig(url: String): Result<RemoteAppConfig> = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder().url(url.trim()).build()
            NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${response.code} ao consultar servidor"))
                }
                val body = response.body?.string().orEmpty()
                val config = gson.fromJson(body, RemoteAppConfig::class.java)
                    ?: return@withContext Result.failure(Exception("Resposta JSON inválida"))
                Result.success(config)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private var activeReceiver: android.content.BroadcastReceiver? = null

    fun enqueueApkDownload(context: Context, apkUrl: String, versionName: String): Long {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val permIntent = android.content.Intent(
                android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(permIntent)
        }

        val fileName = "PatoenseTV-v$versionName.apk"
        val destFile = java.io.File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS),
            fileName
        )
        if (destFile.exists()) destFile.delete()

        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val request = DownloadManager.Request(Uri.parse(apkUrl.trim()))
            .setTitle("Patoense TV v$versionName")
            .setDescription("Baixando atualização...")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(
                context,
                Environment.DIRECTORY_DOWNLOADS,
                fileName
            )
            .setMimeType("application/vnd.android.package-archive")
        val downloadId = dm.enqueue(request)

        activeReceiver?.let { runCatching { context.applicationContext.unregisterReceiver(it) } }
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: android.content.Intent?) {
                val id = intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) ?: -1L
                if (id == downloadId) {
                    runCatching { context.applicationContext.unregisterReceiver(this) }
                    activeReceiver = null
                    val query = DownloadManager.Query().setFilterById(downloadId)
                    dm.query(query)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                            if (status == DownloadManager.STATUS_SUCCESSFUL && destFile.exists()) {
                                val apkUri = androidx.core.content.FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    destFile
                                )
                                val installIntent = android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                                    setDataAndType(apkUri, "application/vnd.android.package-archive")
                                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                    addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(installIntent)
                            }
                        }
                    }
                }
            }
        }
        activeReceiver = receiver
        androidx.core.content.ContextCompat.registerReceiver(
            context.applicationContext,
            receiver,
            android.content.IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            androidx.core.content.ContextCompat.RECEIVER_EXPORTED
        )
        return downloadId
    }
}

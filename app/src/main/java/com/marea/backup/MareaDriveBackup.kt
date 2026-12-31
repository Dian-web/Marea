package com.marea.backup

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.gms.tasks.Task
import com.marea.data.MareaDataStore
import com.marea.data.MareaPersistedState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Respaldo diario en Google Drive: UN solo archivo JSON VISIBLE,
 * «marea-respaldo.json» dentro de la carpeta «MAREA» del Drive de Diego
 * (scope drive.file: la app solo ve los archivos que ella crea), para que
 * Muse pueda leerlo desde el Drive conectado y darle seguimiento.
 * Sobrescrito en cada subida; los duplicados se borran.
 *
 * Autorización con AuthorizationClient de Google Identity: Diego autoriza
 * una vez en su teléfono; después el worker de madrugada renueva el token
 * en silencio. Sin cuenta conectada la app sigue igual, sin errores feos.
 */
object MareaDriveBackup {

    const val FILE_NAME = "marea-respaldo.json"
    const val FOLDER_NAME = "MAREA"
    private const val SCOPE = "https://www.googleapis.com/auth/drive.file"
    private const val WORK_PERIODIC = "marea_work_drive_backup"
    private val BACKUP_TIME: LocalTime = LocalTime.of(3, 30)

    sealed interface UploadResult {
        data class Success(val fileId: String, val uploadedAtMillis: Long) : UploadResult
        /** Diego debe autorizar en pantalla; lanzar [pendingIntent]. */
        data class NeedsConsent(val pendingIntent: PendingIntent) : UploadResult
        data class Failure(val message: String, val retryable: Boolean = false) : UploadResult
    }

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    // ------------------------------------------------------------------
    // Programación: periódico diario en ventana nocturna, con red.
    // ------------------------------------------------------------------

    fun ensureScheduled(context: Context) {
        val request = PeriodicWorkRequestBuilder<DriveBackupWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(delayUntilNext(BACKUP_TIME), TimeUnit.MILLISECONDS)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniquePeriodicWork(
                WORK_PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
    }

    fun cancelScheduled(context: Context) {
        WorkManager.getInstance(context.applicationContext)
            .cancelUniqueWork(WORK_PERIODIC)
    }

    private fun delayUntilNext(time: LocalTime): Long {
        val now = LocalDateTime.now()
        var target = now.toLocalDate().atTime(time)
        if (!target.isAfter(now)) target = target.plusDays(1)
        return Duration.between(now, target).toMillis().coerceAtLeast(0L)
    }

    // ------------------------------------------------------------------
    // Autorización + subida
    // ------------------------------------------------------------------

    /**
     * Sube el estado actual. Si falta el consentimiento de Diego devuelve
     * [UploadResult.NeedsConsent] con el intent para lanzarlo desde la UI;
     * en segundo plano (worker) ese caso simplemente no sube nada.
     */
    suspend fun uploadNow(context: Context): UploadResult {
        val appContext = context.applicationContext
        val auth = runCatching { authorize(appContext) }.getOrElse { error ->
            return UploadResult.Failure(error.message ?: "Sin autorización")
        }
        val token = auth.accessToken
        if (auth.hasResolution() && token.isNullOrBlank()) {
            val pending = auth.pendingIntent
            return if (pending != null) {
                UploadResult.NeedsConsent(pending)
            } else {
                UploadResult.Failure("Falta autorizar la cuenta")
            }
        }
        if (token.isNullOrBlank()) {
            return UploadResult.Failure("Falta autorizar la cuenta")
        }
        return uploadWithToken(appContext, token)
    }

    /** Tras lanzar el consentimiento, completa la subida con el resultado. */
    suspend fun uploadAfterConsent(context: Context, data: Intent?): UploadResult {
        val appContext = context.applicationContext
        val auth = runCatching {
            Identity.getAuthorizationClient(appContext)
                .getAuthorizationResultFromIntent(data)
        }.getOrElse { error ->
            return UploadResult.Failure(error.message ?: "Autorización cancelada")
        }
        val token = auth.accessToken
        if (token.isNullOrBlank()) {
            return UploadResult.Failure("Autorización cancelada")
        }
        return uploadWithToken(appContext, token)
    }

    private suspend fun authorize(context: Context): AuthorizationResult {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(SCOPE)))
            .build()
        return Identity.getAuthorizationClient(context).authorize(request).await()
    }

    private suspend fun uploadWithToken(context: Context, token: String): UploadResult {
        return withContext(Dispatchers.IO) {
            try {
                val state = MareaDataStore(context).load()
                val payload = buildPayload(state)
                val folderId = ensureFolderId(token)
                val existing = listBackupFiles(token)
                val fileId = if (existing.isEmpty()) {
                    createBackupFile(token, folderId, payload)
                } else {
                    // Sobrescribe el primero, lo deja dentro de «MAREA» y
                    // borra cualquier duplicado: siempre un solo archivo.
                    val keep = existing.first()
                    updateBackupFile(token, keep.id, payload)
                    if (folderId !in keep.parents) {
                        runCatching { moveToFolder(token, keep.id, folderId, keep.parents) }
                    }
                    existing.drop(1).forEach { extra ->
                        runCatching { deleteFile(token, extra.id) }
                    }
                    keep.id
                }
                val now = System.currentTimeMillis()
                MareaDataStore(context).update { current ->
                    current.copy(
                        driveBackupConnected = true,
                        driveBackupFileId = fileId,
                        driveLastUploadMillis = now,
                        driveLastUploadOk = true
                    )
                }
                UploadResult.Success(fileId, now)
            } catch (error: IOException) {
                markFailed(context)
                UploadResult.Failure(error.message ?: "Sin conexión", retryable = true)
            } catch (error: Exception) {
                markFailed(context)
                UploadResult.Failure(error.message ?: "No se pudo subir")
            }
        }
    }

    private suspend fun markFailed(context: Context) {
        runCatching {
            MareaDataStore(context).update { current ->
                current.copy(driveLastUploadOk = false)
            }
        }
    }

    private fun buildPayload(state: MareaPersistedState): String {
        val exportedAt = System.currentTimeMillis()
        return buildString {
            append("{\n")
            append("  \"app\": \"MAREA\",\n")
            append("  \"formato\": 1,\n")
            append("  \"exportadoEnMillis\": ").append(exportedAt).append(",\n")
            append("  \"estado\": ").append(json.encodeToString(state)).append("\n")
            append("}\n")
        }
    }

    // ------------------------------------------------------------------
    // Drive REST (sin librería pesada): carpeta visible «MAREA», un archivo.
    // Con drive.file la app solo ve lo que ella misma creó.
    // ------------------------------------------------------------------

    private data class DriveEntry(val id: String, val parents: List<String>)

    private fun listByName(token: String, name: String, folder: Boolean): List<DriveEntry> {
        val mime = if (folder) " and mimeType = 'application/vnd.google-apps.folder'"
        else " and mimeType != 'application/vnd.google-apps.folder'"
        val query = URLEncoder.encode("name = '$name' and trashed = false$mime", "UTF-8")
        val url = "https://www.googleapis.com/drive/v3/files" +
            "?q=$query&fields=files(id,name,parents,modifiedTime)&orderBy=modifiedTime desc"
        val body = http(token, "GET", url, null, null)
        val files = JSONObject(body).optJSONArray("files") ?: return emptyList()
        return List(files.length()) { index ->
            val file = files.getJSONObject(index)
            val parents = file.optJSONArray("parents")
            DriveEntry(
                id = file.getString("id"),
                parents = if (parents == null) emptyList()
                else List(parents.length()) { parents.getString(it) }
            )
        }
    }

    private fun ensureFolderId(token: String): String {
        val folders = listByName(token, FOLDER_NAME, folder = true)
        folders.drop(1).forEach { extra -> runCatching { deleteFile(token, extra.id) } }
        folders.firstOrNull()?.let { return it.id }
        val metadata = JSONObject()
            .put("name", FOLDER_NAME)
            .put("mimeType", "application/vnd.google-apps.folder")
            .toString()
        val response = http(
            token, "POST",
            "https://www.googleapis.com/drive/v3/files?fields=id",
            metadata.toByteArray(Charsets.UTF_8),
            "application/json; charset=UTF-8"
        )
        return JSONObject(response).getString("id")
    }

    private fun listBackupFiles(token: String): List<DriveEntry> =
        listByName(token, FILE_NAME, folder = false)

    private fun moveToFolder(token: String, fileId: String, folderId: String, parents: List<String>) {
        val remove = if (parents.isEmpty()) "" else "&removeParents=" + parents.joinToString(",")
        http(
            token, "PATCH",
            "https://www.googleapis.com/drive/v3/files/$fileId?addParents=$folderId$remove&fields=id,parents",
            "{}".toByteArray(Charsets.UTF_8),
            "application/json; charset=UTF-8"
        )
    }

    private fun createBackupFile(token: String, folderId: String, payload: String): String {
        val boundary = "marea-" + System.currentTimeMillis()
        val metadata = JSONObject()
            .put("name", FILE_NAME)
            .put("mimeType", "application/json")
            .put("parents", org.json.JSONArray().put(folderId))
            .toString()
        val body = buildString {
            append("--").append(boundary).append("\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(metadata).append("\r\n")
            append("--").append(boundary).append("\r\n")
            append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
            append(payload).append("\r\n")
            append("--").append(boundary).append("--\r\n")
        }
        val response = http(
            token,
            "POST",
            "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart&fields=id",
            body.toByteArray(Charsets.UTF_8),
            "multipart/related; boundary=$boundary"
        )
        return JSONObject(response).getString("id")
    }

    private fun updateBackupFile(token: String, fileId: String, payload: String) {
        http(
            token,
            "PATCH",
            "https://www.googleapis.com/upload/drive/v3/files/$fileId?uploadType=media",
            payload.toByteArray(Charsets.UTF_8),
            "application/json; charset=UTF-8"
        )
    }

    private fun deleteFile(token: String, fileId: String) {
        http(token, "DELETE", "https://www.googleapis.com/drive/v3/files/$fileId", null, null)
    }

    private fun http(
        token: String,
        method: String,
        url: String,
        body: ByteArray?,
        contentType: String?
    ): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 20_000
            readTimeout = 30_000
            setRequestProperty("Authorization", "Bearer $token")
            if (contentType != null) setRequestProperty("Content-Type", contentType)
            if (body != null) {
                doOutput = true
                setFixedLengthStreamingMode(body.size)
            }
        }
        try {
            if (body != null) {
                connection.outputStream.use { it.write(body) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream
            else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                .orEmpty()
            if (code !in 200..299) {
                throw IOException("Drive respondió $code")
            }
            return text
        } finally {
            connection.disconnect()
        }
    }

    private suspend fun <T> Task<T>.await(): T =
        suspendCancellableCoroutine { continuation ->
            addOnSuccessListener { result ->
                if (continuation.isActive) continuation.resume(result)
            }
            addOnFailureListener { error ->
                if (continuation.isActive) continuation.resumeWithException(error)
            }
            addOnCanceledListener {
                if (continuation.isActive) {
                    continuation.resumeWithException(
                        IOException("Autorización cancelada")
                    )
                }
            }
        }
}

/**
 * Worker de madrugada: sube el único archivo de respaldo. Si Diego aún no
 * conecta su cuenta o revocó el acceso, termina en silencio; si es la red,
 * WorkManager reintenta con backoff.
 */
class DriveBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val state = MareaDataStore(applicationContext).load()
        if (!state.driveBackupConnected) return Result.success()
        return when (val result = MareaDriveBackup.uploadNow(applicationContext)) {
            is MareaDriveBackup.UploadResult.Success -> Result.success()
            is MareaDriveBackup.UploadResult.NeedsConsent -> Result.success()
            is MareaDriveBackup.UploadResult.Failure ->
                if (result.retryable && runAttemptCount < 3) Result.retry()
                else Result.success()
        }
    }
}

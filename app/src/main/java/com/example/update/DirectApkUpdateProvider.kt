package com.example.update

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

private const val TAG = "DirectApkUpdate"
private val SHA256_REGEX = Regex("^[a-fA-F0-9]{64}$")

/**
 * Provedor modular para distribuição independente via HTTPS + APK.
 * Usa exclusivamente HTTPS para manifesto e origem do pacote, e delega o download/instalação
 * ao fluxo oficial do Android com confirmação explícita do usuário (Intent.ACTION_VIEW),
 * evitando permissões restritas ou instalação silenciosa sem consentimento.
 */
class DirectApkUpdateProvider(
    private val manifestUrl: String = BuildConfig.COIA_UPDATE_MANIFEST_URL,
    private val currentVersionCode: Int = BuildConfig.VERSION_CODE,
    private val currentVersionName: String = BuildConfig.VERSION_NAME
) : AppUpdateProvider {

    override val channel: DistributionChannel = DistributionChannel.DIRECT_APK

    override suspend fun checkForUpdate(): UpdateCheckResult {
        val trimmedUrl = manifestUrl.trim()
        if (trimmedUrl.isBlank()) {
            return UpdateCheckResult.ChannelNotConfigured(
                channel = DistributionChannel.DIRECT_APK,
                message = "Nenhum repositório externo de atualização APK foi configurado nesta compilação."
            )
        }
        if (!trimmedUrl.startsWith("https://", ignoreCase = true)) {
            return UpdateCheckResult.Failure(
                message = "Origem de atualização bloqueada por exigir conexão segura HTTPS.",
                isNetworkError = false
            )
        }

        return withContext(Dispatchers.IO) {
            try {
                val jsonBody = fetchHttpsText(trimmedUrl)
                parseManifestJson(jsonBody, currentVersionCode, currentVersionName)
            } catch (e: Exception) {
                Log.w(TAG, "Erro ao verificar manifesto HTTPS de atualização", e)
                UpdateCheckResult.Failure(
                    message = "Não foi possível consultar atualizações no servidor.",
                    isNetworkError = true
                )
            }
        }
    }

    suspend fun tryFetchReleaseNotesForVersion(targetVersionCode: Int): Pair<String, String>? {
        val trimmedUrl = manifestUrl.trim()
        if (trimmedUrl.isBlank() || !trimmedUrl.startsWith("https://", ignoreCase = true)) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val result = parseManifestJson(fetchHttpsText(trimmedUrl), currentVersionCode, currentVersionName)
                if (result is UpdateCheckResult.Available && result.info.availableVersionCode == targetVersionCode) {
                    result.info.availableVersionName to result.info.releaseNotes
                } else {
                    null
                }
            }.getOrNull()
        }
    }

    override fun startUpdateFlow(
        info: AppUpdateInfoModel,
        launcher: ActivityResultLauncher<IntentSenderRequest>,
        context: Context
    ): Boolean {
        val url = info.downloadUrl?.trim().orEmpty()
        if (!url.startsWith("https://", ignoreCase = true)) return false
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        }.getOrElse { err ->
            Log.e(TAG, "Falha ao abrir página/APK HTTPS com confirmação do sistema", err)
            false
        }
    }

    override suspend fun completeFlexibleUpdate(): Result<Unit> = Result.success(Unit)

    override fun registerInstallListener(onStateChanged: (ProviderInstallProgress) -> Unit) = Unit

    override fun unregisterInstallListener() = Unit

    private fun fetchHttpsText(urlString: String): String {
        val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("Accept", "application/json")
        }
        return try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code")
            }
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        fun parseManifestJson(
            jsonText: String,
            currentVersionCode: Int,
            currentVersionName: String
        ): UpdateCheckResult {
            return try {
                val root = JSONObject(jsonText)
                val remoteCode = root.optInt("versionCode", -1)
                val remoteName = root.optString("versionName", "").trim()
                if (remoteCode <= 0 || remoteName.isBlank()) {
                    return UpdateCheckResult.Failure(
                        message = "Manifesto de atualização inválido.",
                        isNetworkError = false
                    )
                }

                if (remoteCode <= currentVersionCode) {
                    return UpdateCheckResult.UpToDate(DistributionChannel.DIRECT_APK)
                }

                val downloadUrl = root.optString("downloadUrl", "").trim()
                if (!downloadUrl.startsWith("https://", ignoreCase = true)) {
                    return UpdateCheckResult.Failure(
                        message = "Link de atualização rejeitado por não usar HTTPS.",
                        isNetworkError = false
                    )
                }

                val sha256 = root.optString("sha256", "").trim().takeIf { it.isNotEmpty() }
                if (sha256 != null && !SHA256_REGEX.matches(sha256)) {
                    return UpdateCheckResult.Failure(
                        message = "Assinatura SHA-256 do manifesto está em formato inválido.",
                        isNetworkError = false
                    )
                }

                val minSupported = root.optInt("minSupportedVersionCode", 0)
                val mandatoryFlag = root.optBoolean("mandatory", false)
                val rawPriority = root.optString("priority", "MEDIUM").uppercase()
                val priority = when (rawPriority) {
                    "CRITICAL", "MANDATORY" -> UpdatePriority.CRITICAL
                    "HIGH" -> UpdatePriority.HIGH
                    "LOW" -> UpdatePriority.LOW
                    else -> UpdatePriority.MEDIUM
                }

                val isMandatory = mandatoryFlag ||
                    priority == UpdatePriority.CRITICAL ||
                    (minSupported > 0 && currentVersionCode < minSupported)

                val notes = parseReleaseNotes(root)
                val model = AppUpdateInfoModel(
                    currentVersionCode = currentVersionCode,
                    currentVersionName = currentVersionName,
                    availableVersionCode = remoteCode,
                    availableVersionName = remoteName,
                    releaseNotes = notes,
                    priority = if (isMandatory) UpdatePriority.CRITICAL else priority,
                    updateMode = if (isMandatory) UpdateMode.MANDATORY else UpdateMode.FLEXIBLE,
                    distributionChannel = DistributionChannel.DIRECT_APK,
                    downloadUrl = downloadUrl,
                    sha256Checksum = sha256,
                    supportsInAppFlow = false
                )
                UpdateCheckResult.Available(info = model)
            } catch (_: Exception) {
                UpdateCheckResult.Failure(
                    message = "Não foi possível interpretar os metadados de versão.",
                    isNetworkError = false
                )
            }
        }

        private fun parseReleaseNotes(root: JSONObject): String {
            val array = root.optJSONArray("releaseNotes")
            if (array != null && array.length() > 0) {
                val lines = buildList {
                    for (i in 0 until array.length()) {
                        val line = array.optString(i).trim()
                        if (line.isNotEmpty()) add("• $line")
                    }
                }
                if (lines.isNotEmpty()) return lines.joinToString("\n")
            }
            val single = root.optString("releaseNotes", "").trim()
            return single.ifBlank { "Melhorias de estabilidade, segurança e compatibilidade OBD2." }
        }

        fun verifySha256(file: File, expectedHex: String): Boolean {
            if (!file.exists() || !SHA256_REGEX.matches(expectedHex.trim())) return false
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buffer = ByteArray(8192)
                var read = input.read(buffer)
                while (read != -1) {
                    digest.update(buffer, 0, read)
                    read = input.read(buffer)
                }
            }
            val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
            return actualHex.equals(expectedHex.trim(), ignoreCase = true)
        }
    }
}

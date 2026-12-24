package io.github.ald3b4r4n.argos.android.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import io.github.ald3b4r4n.argos.android.BuildConfig
import io.github.ald3b4r4n.argos.core.ReleaseClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Verificação de integridade e instalação do APK de atualização no Android
 * (SHA-256 da release, pacote, versão maior e mesma assinatura digital).
 */
class UpdateInstaller(private val context: Context) {

    class UpdateException(val reason: Reason) : Exception(reason.name)

    enum class Reason { NETWORK, CHECKSUM, WRONG_PACKAGE, NOT_NEWER, SIGNATURE, NO_APK }

    data class Checksums(val sha256Url: String?, val sumsUrl: String?, val apkName: String?)

    private val client = ReleaseClient(userAgent = "Argos-Android/${BuildConfig.VERSION_NAME}")

    fun canInstall(): Boolean = context.packageManager.canRequestPackageInstalls()

    fun openInstallPermission() {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    suspend fun verify(apk: File, check: Checksums) = withContext(Dispatchers.IO) {
        if (!apk.isFile || apk.length() == 0L || apk.length() > MAX_BYTES) {
            apk.delete()
            throw UpdateException(Reason.NETWORK)
        }
        val expected = runCatching { expectedSha(check) }.getOrNull()
        if (expected != null && ReleaseClient.sha256Hex(apk) != expected) {
            apk.delete()
            throw UpdateException(Reason.CHECKSUM)
        }
        verifyPackage(apk)
    }

    private fun expectedSha(c: Checksums): String? {
        c.sha256Url?.let { return ReleaseClient.parseSingleSha256(client.fetchText(it)) }
        val sums = c.sumsUrl ?: return null
        val name = c.apkName ?: return null
        return ReleaseClient.parseSumsLine(client.fetchText(sums), name)
    }

    private fun verifyPackage(apk: File) {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val archive = pm.getPackageArchiveInfo(apk.path, flags)
            ?: run { apk.delete(); throw UpdateException(Reason.WRONG_PACKAGE) }
        if (archive.packageName != context.packageName) {
            apk.delete()
            throw UpdateException(Reason.WRONG_PACKAGE)
        }
        if (archive.longVersionCode <= BuildConfig.VERSION_CODE.toLong()) {
            throw UpdateException(Reason.NOT_NEWER)
        }
        val installed = pm.getPackageInfo(context.packageName, flags)
        val a = signatures(archive)
        val b = signatures(installed)
        if (a.isNotEmpty() && b.isNotEmpty() && a != b) {
            apk.delete()
            throw UpdateException(Reason.SIGNATURE)
        }
    }

    fun install(apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    companion object {
        private const val MAX_BYTES = 300L * 1024 * 1024

        private fun signatures(info: PackageInfo): Set<String> {
            val sigs = info.signingInfo?.let {
                if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory
            }
            return sigs.orEmpty().map { bytes ->
                MessageDigest.getInstance("SHA-256").digest(bytes.toByteArray()).joinToString("") { "%02x".format(it) }
            }.toSet()
        }
    }
}

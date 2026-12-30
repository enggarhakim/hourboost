package id.nggr.hourboost.update

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File

/** The parts of an update that only Android can do. */
class PackageCheck(private val context: Context) {

    /** An update must carry the same name and key. Checking first allows a helpful message. */
    fun isInstallable(file: File): Boolean {
        val packages = context.packageManager
        val candidate = packages.getPackageArchiveInfo(file.path, FLAGS) ?: return false
        if (candidate.packageName != context.packageName) return false
        val expected = signers(packages.getPackageInfo(context.packageName, FLAGS))
        val actual = signers(candidate)
        // Some versions of Android do not report the key of a file. The installer still checks it.
        return actual.isEmpty() || actual == expected
    }

    @Suppress("DEPRECATION")
    private fun signers(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
        } else {
            info.signatures
        }
        return signatures.orEmpty().map { it.toCharsString() }.toSet()
    }

    /** Hands the package to Android, which asks the user before it installs anything. */
    fun install(activity: Context, file: File): Boolean = try {
        val uri = FileProvider.getUriForFile(activity, "${context.packageName}.files", file)
        activity.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

    private companion object {
        @Suppress("DEPRECATION")
        val FLAGS = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
    }
}

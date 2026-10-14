package com.naryzach.pocketstudio.ui.backup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.naryzach.pocketstudio.AppContainer
import com.naryzach.pocketstudio.data.backup.BackupException
import com.naryzach.pocketstudio.data.backup.PinnedTls
import com.naryzach.pocketstudio.data.backup.RemoteFile
import com.naryzach.pocketstudio.data.backup.RestoreReport
import com.naryzach.pocketstudio.data.backup.SyncTarget
import com.naryzach.pocketstudio.data.backup.WebDavDestination
import com.naryzach.pocketstudio.data.settings.AppSettings
import com.naryzach.pocketstudio.data.settings.SecretStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** The result of "Test connection". */
data class TestOutcome(val ok: Boolean, val message: String, val certificateProblem: Boolean = false)

/** What the restore dialog is showing. */
sealed interface RestoreUi {
    data class Loading(val target: SyncTarget) : RestoreUi
    data class Choose(val target: SyncTarget, val libraries: List<RemoteFile>) : RestoreUi
    data class Failed(val message: String) : RestoreUi
    data class Done(val report: RestoreReport) : RestoreUi
}

class BackupViewModel(private val c: AppContainer) : ViewModel() {
    val settings: StateFlow<AppSettings> = c.settings.state
    val progress = c.sync.progress
    val lastRun = c.sync.lastRun

    val tests = MutableStateFlow<Map<SyncTarget, TestOutcome>>(emptyMap())
    val testing = MutableStateFlow<SyncTarget?>(null)

    /** A certificate fingerprint waiting for the person to approve it. */
    val certPrompt = MutableStateFlow<String?>(null)
    val restore = MutableStateFlow<RestoreUi?>(null)

    fun hasPassword() = c.secrets.has(SecretStore.WEBDAV_PASSWORD)
    fun password(): String = c.secrets.get(SecretStore.WEBDAV_PASSWORD).orEmpty()
    fun setPassword(value: String) = c.secrets.put(SecretStore.WEBDAV_PASSWORD, value)

    /** [reschedule] re-applies the automatic backup schedule; typing in a text field doesn't need that on every keystroke. */
    fun update(reschedule: Boolean = true, transform: (AppSettings) -> AppSettings) {
        c.settings.update(transform)
        if (reschedule) c.sync.applySchedule()
    }

    fun backupNow() = c.sync.backupNow()

    fun test(target: SyncTarget, passwordInField: String? = null) {
        viewModelScope.launch {
            testing.value = target
            val outcome = try {
                val dest = c.sync.destinationFor(target, c.settings.current, passwordInField) ?: throw BackupException("Fill in the details first.")
                TestOutcome(true, dest.test())
            } catch (e: BackupException) {
                TestOutcome(false, e.message ?: "That didn't work.", certificateProblem = e.kind == BackupException.Kind.CERTIFICATE)
            } catch (e: Exception) {
                TestOutcome(false, e.message ?: e.javaClass.simpleName)
            }
            tests.value = tests.value + (target to outcome)
            testing.value = null
        }
    }

    /** Looks at the server's certificate (sending no password) so the person can decide whether to trust it. */
    fun reviewCertificate() {
        viewModelScope.launch {
            try {
                val url = WebDavDestination.normalize(c.settings.current.webDav.url).toString()
                certPrompt.value = PinnedTls.fetchFingerprint(url)
            } catch (e: Exception) {
                tests.value = tests.value + (SyncTarget.WEBDAV to TestOutcome(false, (e as? BackupException)?.message ?: "Couldn't read the certificate: ${e.message}"))
            }
        }
    }

    fun trustCertificate(fingerprint: String) {
        update { it.copy(webDav = it.webDav.copy(trustedCertSha256 = fingerprint)) }
        certPrompt.value = null
        tests.value = tests.value - SyncTarget.WEBDAV
    }

    fun dismissCertificate() { certPrompt.value = null }

    // ---- restoring ---------------------------------------------------------------------------------------------

    fun startRestore(target: SyncTarget) {
        viewModelScope.launch {
            restore.value = RestoreUi.Loading(target)
            restore.value = try {
                val libraries = c.sync.listLibraries(target)
                if (libraries.isEmpty()) RestoreUi.Failed("There's no backup in that location yet.") else RestoreUi.Choose(target, libraries)
            } catch (e: BackupException) {
                RestoreUi.Failed(e.message ?: "Couldn't look in that location.")
            } catch (e: Exception) {
                RestoreUi.Failed("Couldn't look in that location: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    fun restoreFrom(target: SyncTarget, library: RemoteFile) {
        restore.value = RestoreUi.Loading(target)
        // runs on the app's scope so leaving the screen doesn't cut a long download short
        c.scope.launch {
            val report = c.sync.restore(target, library)
            restore.value = if (report.message != null) RestoreUi.Failed(report.message) else RestoreUi.Done(report)
        }
    }

    fun dismissRestore() { restore.value = null }
}

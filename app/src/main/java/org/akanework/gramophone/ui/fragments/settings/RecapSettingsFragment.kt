/*
 *     Copyright (C) 2026 Akane Foundation
 *
 *     Gramophone is free software: you can redistribute it and/or modify
 *     it under the terms of the GNU General Public License as published by
 *     the Free Software Foundation, either version 3 of the License, or
 *     (at your option) any later version.
 *
 *     Gramophone is distributed in the hope that it will be useful,
 *     but WITHOUT ANY WARRANTY; without even the implied warranty of
 *     MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *     GNU General Public License for more details.
 *
 *     You should have received a copy of the GNU General Public License
 *     along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.akanework.gramophone.ui.fragments.settings

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.preference.Preference
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.recap.RecapBackup
import org.akanework.gramophone.logic.recap.RecapPrivacy
import org.akanework.gramophone.logic.recap.RecapRepository
import org.akanework.gramophone.logic.recap.RecapSettings
import org.akanework.gramophone.ui.fragments.BasePreferenceFragment
import org.akanework.gramophone.ui.fragments.BaseSettingsActivity
import org.akanework.gramophone.ui.fragments.recap.RecapActivity
import org.akanework.gramophone.ui.fragments.recap.RecapOptInDialog

class RecapSettingsActivity : BaseSettingsActivity(
    R.string.recap,
    { RecapSettingsFragment() })

/**
 * Settings of the listening recap.
 */
class RecapSettingsFragment : BasePreferenceFragment() {

    private val exportLauncher: ActivityResultLauncher<String> =
        registerForActivityResult(ActivityResultContracts.CreateDocument(RecapBackup.MIME_TYPE)) { uri ->
            if (uri != null) doExport(uri)
        }

    private val importLauncher: ActivityResultLauncher<Array<String>> =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) doImport(uri)
        }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        setPreferencesFromResource(R.xml.settings_recap, rootKey)
    }

    override fun onStart() {
        super.onStart()
        updateSummaries()
    }

    override fun onSharedPreferenceChanged(sharedPreferences: android.content.SharedPreferences?, key: String?) {
        super.onSharedPreferenceChanged(sharedPreferences, key)
        val context = context ?: return
        when (key) {
            RecapSettings.KEY_ENABLED -> {
                // The switch writes the value itself; only the grace period has to be kept in sync.
                RecapSettings.onEnabledChanged(context, RecapSettings.isEnabled(context))
                RecapSettings.updateNotifications(context)
                updateSummaries()
                if (RecapSettings.isEnabled(context)) {
                    // The notifications need a permission on Android 13 and later.
                    RecapOptInDialog.showNotificationPermissionDialogIfNeeded(requireActivity())
                }
            }

            RecapSettings.KEY_NOTIFICATIONS -> {
                RecapSettings.updateNotifications(context)
                updateSummaries()
            }
        }
    }

    private fun updateSummaries() {
        val context = requireContext()
        findPreference<Preference>("recap_enabled")?.summary = if (RecapSettings.isEnabled(context)) {
            getString(R.string.recap_enabled_summary)
        } else {
            getString(R.string.recap_disabled_summary)
        }
        findPreference<Preference>("recap_hide_mode")?.summary = if (RecapPrivacy.hideMode) {
            getString(R.string.recap_hide_mode_active_summary)
        } else {
            getString(R.string.recap_hide_mode_summary)
        }
        findPreference<Preference>("recap_delete_data")?.isEnabled =
            RecapSettings.isEnabled(context)
        findPreference<androidx.preference.SwitchPreferenceCompat>("recap_notifications")
            ?.isEnabled = RecapSettings.isEnabled(context)
    }

    override fun onPreferenceTreeClick(preference: Preference): Boolean {
        when (preference.key) {
            "recap_open" -> {
                startActivity(Intent(requireContext(), RecapActivity::class.java))
                return true
            }

            "recap_hide_mode" -> {
                val enabled = RecapPrivacy.toggle()
                updateSummaries()
                showMessage(
                    getString(
                        if (enabled) R.string.recap_hide_mode_enabled
                        else R.string.recap_hide_mode_disabled
                    )
                )
                return true
            }

            "recap_export" -> {
                exportLauncher.launch("gramophone-recap-${System.currentTimeMillis()}.json")
                return true
            }

            "recap_share" -> {
                doShare()
                return true
            }

            "recap_import" -> {
                importLauncher.launch(arrayOf(RecapBackup.MIME_TYPE, "text/plain", "*/*"))
                return true
            }

            "recap_delete_data" -> {
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.recap_delete_data)
                    .setMessage(R.string.recap_delete_data_confirm)
                    .setPositiveButton(R.string.delete) { _, _ ->
                        val context = requireContext()
                        viewLifecycleOwner.lifecycleScope.launch {
                            withContext(Dispatchers.IO) {
                                RecapSettings.deleteData(context)
                            }
                            showMessage(getString(R.string.recap_data_deleted))
                        }
                    }
                    .setNegativeButton(android.R.string.cancel) { _, _ -> }
                    .show()
                return true
            }
        }
        return super.onPreferenceTreeClick(preference)
    }

    private fun doExport(uri: Uri) {
        val context = requireContext()
        viewLifecycleOwner.lifecycleScope.launch {
            val result = RecapBackup.export(context, uri)
            showMessage(
                result.fold(
                    onSuccess = { getString(R.string.recap_export_done, it) },
                    onFailure = {
                        getString(
                            R.string.recap_export_failed,
                            it.message ?: it.javaClass.simpleName
                        )
                    }
                )
            )
        }
    }

    private fun doImport(uri: Uri) {
        val context = requireContext()
        viewLifecycleOwner.lifecycleScope.launch {
            val result = RecapBackup.import(context, uri)
            showMessage(
                result.fold(
                    onSuccess = { getString(R.string.recap_import_done, it) },
                    onFailure = {
                        getString(
                            R.string.recap_import_failed,
                            it.message ?: it.javaClass.simpleName
                        )
                    }
                )
            )
        }
    }

    /**
     * Writes the backup into the cache and sends it with the system share sheet, so that the
     * user can send it to another device.
     */
    private fun doShare() {
        val context = requireContext()
        viewLifecycleOwner.lifecycleScope.launch {
            val result = RecapBackup.exportToCache(context)
            result.fold(
                onSuccess = { file ->
                    val uri = RecapBackup.shareUri(context, file)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = RecapBackup.MIME_TYPE
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.recap))
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try {
                        startActivity(
                            Intent.createChooser(intent, context.getString(R.string.recap_share))
                        )
                    } catch (e: Exception) {
                        showMessage(
                            getString(
                                R.string.recap_share_failed,
                                e.message ?: e.javaClass.simpleName
                            )
                        )
                    }
                },
                onFailure = {
                    showMessage(
                        getString(
                            R.string.recap_share_failed,
                            it.message ?: it.javaClass.simpleName
                        )
                    )
                }
            )
        }
    }

    private fun showMessage(message: String) {
        val view = view ?: return
        Snackbar.make(view, message, Snackbar.LENGTH_LONG).show()
    }
}

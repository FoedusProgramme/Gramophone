/*
 *     Copyright (C) 2024 Akane Foundation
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

package org.akanework.gramophone.logic.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.core.view.marginBottom
import androidx.core.view.marginLeft
import androidx.core.view.marginRight
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import org.akanework.gramophone.BuildConfig
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.allowDiskAccessInStrictMode
import org.akanework.gramophone.logic.enableEdgeToEdgePaddingListener
import org.akanework.gramophone.logic.hasOsClipboardDialog
import org.akanework.gramophone.logic.updateMargin
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * BugHandlerActivity:
 *   Shows the crash log and copies it to the clipboard.
 *   Nova Music does not send crash reports anywhere automatically.
 */
class BugHandlerActivity : BaseActivity() {

    private var log = "(null)"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_bug_handler)
        findViewById<View>(R.id.appbarlayout).enableEdgeToEdgePaddingListener()
        findViewById<MaterialToolbar>(R.id.topAppBar).setNavigationOnClickListener { finish() }
        onBackPressedDispatcher.addCallback { finish() }

        val bugText = findViewById<TextView>(R.id.error)
        val actionShare = findViewById<ExtendedFloatingActionButton>(R.id.actionShare)
        val exceptionMessage = intent.getStringExtra("exception_message")
        val threadName = intent.getStringExtra("thread")

        val deviceBrand = Build.BRAND
        val deviceModel = Build.MODEL
        val sdkLevel = Build.VERSION.SDK_INT
        val currentDateTime = Calendar.getInstance().time
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        val formattedDateTime = formatter.format(currentDateTime)
        val appVersion = BuildConfig.MY_VERSION_NAME

        log = StringBuilder()
            .append(getString(R.string.crash_gramophone_version))
            .append(':')
            .append(' ')
            .append(appVersion)
            .append(" (")
            .append(packageName)
            .append(')')
            .append('\n')
            .append('\n')
            .append(getString(R.string.crash_rtype))
            .append(':')
            .append(" ")
            .append(BuildConfig.RELEASE_TYPE)
            .append('\n')
            .append(getString(R.string.crash_phone_brand))
            .append(':')
            .append("        ")
            .append(deviceBrand)
            .append('\n')
            .append(getString(R.string.crash_phone_model))
            .append(':')
            .append("        ")
            .append(deviceModel)
            .append('\n')
            .append(getString(R.string.crash_sdk_level))
            .append(':')
            .append("    ")
            .append(sdkLevel)
            .append('\n')
            .append(getString(R.string.crash_thread))
            .append(':')
            .append("       ")
            .append(threadName)
            .append('\n')
            .append('\n')
            .append('\n')
            .append(getString(R.string.crash_time))
            .append(':')
            .append("  ")
            .append(formattedDateTime)
            .append('\n')
            .append("--------- beginning of crash")
            .append('\n')
            .append(exceptionMessage)
            .toString()

        // No emailing of crash logs: hide the email card and just copy the log.
        findViewById<View>(R.id.emailCard).visibility = View.GONE
        bugText.typeface = Typeface.MONOSPACE
        bugText.text = log
        val baseLeft = actionShare.marginLeft
        val baseRight = actionShare.marginRight
        val baseBottom = actionShare.marginBottom
        findViewById<View>(R.id.container).enableEdgeToEdgePaddingListener {
            actionShare.updateMargin {
                left = baseLeft + it.left
                right = baseRight + it.right
                bottom = baseBottom + it.bottom
            }
        }
        copyToClipboard()
        actionShare.setOnClickListener {
            val sendIntent = Intent().apply {
                action = Intent.ACTION_SEND
                putExtra(Intent.EXTRA_TITLE, "Nova Music Logs")
                putExtra(Intent.EXTRA_TEXT, bugText.text)
                type = "text/plain"
            }
            val shareIntent = Intent.createChooser(sendIntent, null)
            startActivity(shareIntent)
        }
    }

    private fun copyToClipboard() {
        // Make our life easier by copying the log to clipboard
        val clipboard: ClipboardManager = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("error msg", log)
        allowDiskAccessInStrictMode {
            clipboard.setPrimaryClip(clip)
        }
        if (!hasOsClipboardDialog()) {
            Toast.makeText(this, R.string.crash_clipboard, Toast.LENGTH_LONG).show()
        }
    }
}

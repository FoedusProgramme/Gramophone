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

package org.akanework.gramophone.logic

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.ContentResolver
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.database.Cursor
import android.graphics.Color
import android.graphics.drawable.AnimatedVectorDrawable
import android.graphics.drawable.Drawable
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.os.StrictMode
import android.provider.MediaStore
import android.view.View
import android.view.ViewGroup.MarginLayoutParams
import android.view.ViewPropertyAnimator
import android.view.WindowInsets
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import androidx.core.graphics.Insets
import androidx.core.os.BundleCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.children
import androidx.core.view.updateLayoutParams
import androidx.core.view.updateMargins
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.Log
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.vectordrawable.graphics.drawable.AnimatedVectorDrawableCompat
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.CollapsingToolbarLayout
import kotlinx.coroutines.flow.MutableSharedFlow
import org.akanework.gramophone.BuildConfig
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.GramophonePlaybackService.Companion.SERVICE_GET_AUDIO_FORMAT
import org.akanework.gramophone.logic.GramophonePlaybackService.Companion.SERVICE_GET_LYRICS
import org.akanework.gramophone.logic.GramophonePlaybackService.Companion.SERVICE_QB_AGE
import org.akanework.gramophone.logic.GramophonePlaybackService.Companion.SERVICE_QB_DEL
import org.akanework.gramophone.logic.GramophonePlaybackService.Companion.SERVICE_QB_GET_INACTIVE_LIST
import org.akanework.gramophone.logic.GramophonePlaybackService.Companion.SERVICE_QB_GET_QUEUE_FOR_UI
import org.akanework.gramophone.logic.GramophonePlaybackService.Companion.SERVICE_QB_LOAD_QUEUE
import org.akanework.gramophone.logic.GramophonePlaybackService.Companion.SERVICE_QB_PIN_QUEUE
import org.akanework.gramophone.logic.GramophonePlaybackService.Companion.SERVICE_QB_RENAME_QUEUE
import org.akanework.gramophone.logic.GramophonePlaybackService.Companion.SERVICE_QB_REORDER
import org.akanework.gramophone.logic.GramophonePlaybackService.Companion.SERVICE_QB_UNPIN_QUEUE
import org.akanework.gramophone.logic.GramophonePlaybackService.Companion.SERVICE_QUERY_TIMER
import org.akanework.gramophone.logic.GramophonePlaybackService.Companion.SERVICE_ADD_PLAYLIST_TO_QUEUE
import org.akanework.gramophone.logic.GramophonePlaybackService.Companion.SERVICE_SET_MEDIA_ITEMS_ATOMIC
import org.akanework.gramophone.logic.GramophonePlaybackService.Companion.SERVICE_SET_MEDIA_ITEMS_SEAMLESSLY
import org.akanework.gramophone.logic.GramophonePlaybackService.Companion.SERVICE_SET_TIMER
import org.akanework.gramophone.logic.utils.AfFormatInfo
import org.akanework.gramophone.logic.utils.AudioFormatDetector
import org.akanework.gramophone.logic.utils.AudioTrackInfo
import org.akanework.gramophone.logic.utils.BtCodecInfo
import org.akanework.gramophone.logic.utils.CalculationUtils
import org.akanework.gramophone.logic.utils.Flags
import org.akanework.gramophone.logic.utils.MediaItemList
import org.akanework.gramophone.logic.utils.ReplayGainUtil
import org.akanework.gramophone.logic.utils.SemanticLyrics
import org.akanework.gramophone.ui.MainActivity
import org.jetbrains.annotations.Contract
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import uk.akane.libphonograph.items.EXTRA_FILE
import java.io.File
import java.util.Locale
import kotlin.math.max

fun Player.playOrPause() {
    if (playWhenReady) {
        if (playbackState == Player.STATE_ENDED)
            seekToDefaultPosition()
        else
            pause()
    } else {
        play()
    }
}

fun MediaItem.getFile(): File? {
    return mediaMetadata.extras?.getString(EXTRA_FILE)?.let { File(it) }
}

fun String.toMediaStoreId(): Long? {
    return if (startsWith("MediaStore:"))
        substring("MediaStore:".length).toLongOrNull()
    else null
}

fun MediaItem.requireMediaStoreId(): Long {
    return mediaId.toMediaStoreId()
        ?: throw IllegalArgumentException("Media item with ID $mediaId doesn't appear to be media store item")
}

fun MediaItem.getBitrate(context: Context): Int? {
    val retriever = MediaMetadataRetriever()
    val uri = localConfiguration?.uri ?: return null
    return try {
        retriever.setDataSource(context, uri)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
            ?.toIntOrNull()
    } catch (e: Exception) {
        Log.w("MediaItem", "getBitrate failed", e)
        null
    } finally {
        retriever.release()
    }
}

fun XmlPullParser.skipToEndOfTag() {
    if (eventType != XmlPullParser.START_TAG)
        throw XmlPullParserException("expected start tag in skipToEndOfTag()")
    while (next() != XmlPullParser.END_TAG) {
        // we have a child tag!
        if (eventType == XmlPullParser.START_TAG)
            skipToEndOfTag()
        else if (eventType != XmlPullParser.TEXT)
            throw XmlPullParserException("expected start tag or text in skipToEndOfTag()")
        // else: we have some text, boring
    }
}

fun Activity.closeKeyboard(view: View) {
    if (ViewCompat.getRootWindowInsets(window.decorView)
            ?.isVisible(WindowInsetsCompat.Type.ime()) == true
    ) {
        WindowInsetsControllerCompat(window, view).hide(WindowInsetsCompat.Type.ime())
    }
}

fun Activity.showKeyboard(view: View) {
    view.requestFocus()
    if (ViewCompat.getRootWindowInsets(window.decorView)
            ?.isVisible(WindowInsetsCompat.Type.ime()) == false
    ) {
        WindowInsetsControllerCompat(window, view).show(WindowInsetsCompat.Type.ime())
    }
}

fun Drawable.startAnimation() {
    when (this) {
        is AnimatedVectorDrawable -> start()
        is AnimatedVectorDrawableCompat -> start()
        else -> throw IllegalArgumentException()
    }
}

fun <T> MutableSharedFlow<T>.emitOrDie(value: T) {
    if (!tryEmit(value))
        throw IllegalStateException("tryEmit should have succeeded")
}

fun TextView.setTextAnimation(
    text: CharSequence,
    duration: Long = 300,
    completion: (() -> Unit)? = null,
    skipAnimation: Boolean = false
) {
    val oldTargetText = (getTag(androidx.core.R.id.text) as String?)
    if (oldTargetText == text)
        return // effectively, correct text is/will be set soon.
    // if still fading out, just replace target text. otherwise set target for new anim.
    setTag(androidx.core.R.id.text, if (skipAnimation) null else text)
    if (skipAnimation) {
        (getTag(R.id.fade_in_animation) as ViewPropertyAnimator?)?.cancel()
        (getTag(R.id.fade_out_animation) as ViewPropertyAnimator?)?.cancel()
        this.text = text
        this.alpha = 1f
        this.visibility = View.VISIBLE
        completion?.let { it() }
    } else if (this.text != text) {
        fadOutAnimation(duration) {
            this.text = (getTag(androidx.core.R.id.text) as String?)
            setTag(androidx.core.R.id.text, null)
            fadInAnimation(duration) {
                completion?.let {
                    it()
                }
            }
        }
    } else {
        completion?.let { it() }
    }
}

// ViewExtensions

fun View.fadOutAnimation(
    duration: Long = 300,
    visibility: Int = View.GONE,
    completion: (() -> Unit)? = null
) {
    if (this.visibility != View.VISIBLE) {
        this.visibility = visibility
        completion?.let {
            it()
        }
        return
    }
    (getTag(R.id.fade_in_animation) as ViewPropertyAnimator?)?.cancel()
    (getTag(R.id.fade_out_animation) as ViewPropertyAnimator?)?.cancel()
    setTag(
        R.id.fade_out_animation, animate()
            .alpha(0f)
            .setDuration(CalculationUtils.lerp(0f, duration.toFloat(), this.alpha).toLong())
            .withEndAction {
                this.visibility = visibility
                setTag(R.id.fade_out_animation, null)
                completion?.let {
                    it()
                }
            })
}

fun View.fadInAnimation(duration: Long = 300, completion: (() -> Unit)? = null) {
    (getTag(R.id.fade_in_animation) as ViewPropertyAnimator?)?.cancel()
    (getTag(R.id.fade_out_animation) as ViewPropertyAnimator?)?.cancel()
    alpha = 0f
    visibility = View.VISIBLE
    setTag(
        R.id.fade_in_animation, animate()
            .alpha(1f)
            .setDuration(CalculationUtils.lerp(duration.toFloat(), 0f, this.alpha).toLong())
            .withEndAction {
                setTag(R.id.fade_in_animation, null)
                completion?.let {
                    it()
                }
            })
}

@Suppress("NOTHING_TO_INLINE")
inline fun Int.toLocaleString() = String.format(Locale.getDefault(), "%d", this)

@Suppress("NOTHING_TO_INLINE")
inline fun Int.dpToPx(context: Context): Int =
    (this.toFloat() * context.resources.displayMetrics.density).toInt()

@Suppress("NOTHING_TO_INLINE")
inline fun Float.dpToPx(context: Context): Float =
    (this * context.resources.displayMetrics.density)

fun MediaController.getTimer(): Pair<Int?, Boolean> =
    sendCustomCommand(
        SessionCommand(SERVICE_QUERY_TIMER, Bundle.EMPTY),
        Bundle.EMPTY
    ).get().extras.run {
        (if (containsKey("duration"))
            getInt("duration")
        else null) to (if (containsKey("pauseOnEnd"))
            getBoolean("pauseOnEnd")
        else throw IllegalArgumentException("expected pauseOnEnd to be set"))
    }

fun MediaController.setTimer(value: Int, waitUntilSongEnd: Boolean) {
    sendCustomCommand(
        SessionCommand(SERVICE_SET_TIMER, Bundle.EMPTY).apply {
            customExtras.putInt("duration", value)
            customExtras.putBoolean("pauseOnEnd", waitUntilSongEnd)
        }, Bundle.EMPTY
    )
}

fun MediaController.addPlaylistToQueue(items: List<MediaItem>, playlistUri: String?, playNext: Boolean) {
    sendCustomCommand(
        SessionCommand(SERVICE_ADD_PLAYLIST_TO_QUEUE, Bundle.EMPTY).apply {
            customExtras.putBinder("items", MediaItemList(items))
            customExtras.putBoolean("playNext", playNext)
            playlistUri?.let { customExtras.putString("playlistUri", it) }
        }, Bundle.EMPTY
    )
}

fun MediaController.setMediaItemsSeamlessly(
    items: List<MediaItem>,
    position: Int,
    title: String,
    playlistUri: String? = null
) {
    sendCustomCommand(
        SessionCommand(SERVICE_SET_MEDIA_ITEMS_SEAMLESSLY, Bundle.EMPTY).apply {
            customExtras.putBinder("items", MediaItemList(items))
            customExtras.putInt("position", position)
            customExtras.putString("title", title)
            playlistUri?.let { customExtras.putString("playlistUri", it) }
        }, Bundle.EMPTY
    )
}

fun MediaController.setMediaItemsWithTitle(items: List<MediaItem>, position: Int = C.INDEX_UNSET, title: String,
                                        shuffleEnabled: Boolean? = null, repeatMode: @Player.RepeatMode Int? = null,
                                        playlistUri: String? = null) {
    sendCustomCommand(
        SessionCommand(SERVICE_SET_MEDIA_ITEMS_ATOMIC, Bundle.EMPTY).apply {
            customExtras.putBinder("items", MediaItemList(items))
            customExtras.putInt("position", position)
            customExtras.putString("title", title)
            if (shuffleEnabled != null)
                customExtras.putBoolean("shuffleEnabled", shuffleEnabled)
            if (repeatMode != null)
                customExtras.putInt("repeatMode", repeatMode)
            playlistUri?.let { customExtras.putString("playlistUri", it) }
        }, Bundle.EMPTY
    )
}

inline fun <reified T> MutableList<T>.forEachSupport(skipFirst: Int = 0, operator: (T) -> Unit) {
    val li = listIterator()
    var skip = skipFirst
    while (skip-- > 0) {
        li.next()
    }
    while (li.hasNext()) {
        operator(li.next())
    }
}

inline fun <reified T> MutableList<T>.replaceAllSupport(skipFirst: Int = 0, operator: (T) -> T) {
    val li = listIterator()
    var skip = skipFirst
    while (skip-- > 0) {
        li.next()
    }
    while (li.hasNext()) {
        li.set(operator(li.next()))
    }
}

@Suppress("UNCHECKED_CAST")
fun MediaController.getLyrics(): SemanticLyrics? =
    sendCustomCommand(
        SessionCommand(SERVICE_GET_LYRICS, Bundle.EMPTY),
        Bundle.EMPTY
    ).get().extras.let {
        BundleCompat.getParcelable(it, "lyrics", SemanticLyrics::class.java)
    }

fun MediaController.getAudioFormat(): AudioFormatDetector.AudioFormats =
    sendCustomCommand(
        SessionCommand(SERVICE_GET_AUDIO_FORMAT, Bundle.EMPTY),
        Bundle.EMPTY
    ).get().extras.let {
        AudioFormatDetector.AudioFormats(
            BundleCompat.getParcelableArrayList(
                it, "file_format",
                Bundle::class.java
            )?.let { bundles ->
                bundles.map { bundle ->
                    bundle.getInt("type", C.TRACK_TYPE_UNKNOWN) to
                            (Format.fromBundle(bundle.getBundle("format")!!)
                                    to ReplayGainUtil.ReplayGainInfo.fromBundle(bundle.getBundle("rg")!!))
                }
            },
            it.getBundle("sink_format")?.let { bundle -> Format.fromBundle(bundle) },
            BundleCompat.getParcelable(it, "track_format", AudioTrackInfo::class.java),
            BundleCompat.getParcelable(it, "hal_format", AfFormatInfo::class.java),
            BundleCompat.getParcelable(it, "bt", BtCodecInfo::class.java)
        )
    }

// TODO we do not really need binder for this anymore
fun MediaController.getInactiveQueues(): List<MultiQueueObject> =
    sendCustomCommand(
        SessionCommand(SERVICE_QB_GET_INACTIVE_LIST, Bundle.EMPTY),
        Bundle.EMPTY
    ).get().extras.run {
        val binder = getBinder("allQueues")!!
        MultiQueueList.getList(binder)
    }

// TODO: call without media list
fun MediaController.getInactiveQueue(queueId: Long): MultiQueueObject? =
    sendCustomCommand(
        SessionCommand(SERVICE_QB_GET_QUEUE_FOR_UI, Bundle.EMPTY).apply {
            customExtras.putLong("queueId", queueId)
        }, Bundle.EMPTY
    ).get().extras.run {
        val binder = getBinder("allQueues")!!
        MultiQueueList.getList(binder).firstOrNull()
    }

/**
 * Get full [MultiQueueObject] object with media items and shuffle order.
 *
 * @param queueId Inactive queue id, or specify -1 to retrieve the active queue.
 */
fun MediaController.getQueueForUi(queueId: Long = -1L): Pair<MutableList<Int>, MultiQueueObject>? {
    return sendCustomCommand(
        SessionCommand(SERVICE_QB_GET_QUEUE_FOR_UI, Bundle.EMPTY).apply {
            customExtras.putLong("queueId", queueId)
        }, Bundle.EMPTY
    ).get().extras.run {
        val binder = getBinder("allQueues")!!
        MultiQueueList.getList(binder).map { mq ->
            val indexes: MutableList<Int> = if (mq.shuffleOrder?.data == null) {
                (0 until mq.getSize()).toMutableList()
            } else {
                mq.shuffleOrder!!.data!!.toMutableList()
            }

            Pair(indexes, mq)
        }.firstOrNull()
    }
}

fun MediaController.loadQueue(queueId: Long, startIndex: Int = C.INDEX_UNSET) {
    sendCustomCommand(
        SessionCommand(SERVICE_QB_LOAD_QUEUE, Bundle.EMPTY).apply {
            customExtras.putLong("queueId", queueId)
            customExtras.putInt("startIndex", startIndex)
        }, Bundle.EMPTY
    )
}

fun MediaController.pinQueue(queueId: Long) =
    sendCustomCommand(
        SessionCommand(SERVICE_QB_PIN_QUEUE, Bundle.EMPTY).apply {
            customExtras.putLong("queueId", queueId)
        }, Bundle.EMPTY
    )


fun MediaController.unpinQueue(queueId: Long) =
    sendCustomCommand(
        SessionCommand(SERVICE_QB_UNPIN_QUEUE, Bundle.EMPTY).apply {
            customExtras.putLong("queueId", queueId)
        }, Bundle.EMPTY
    )


fun MediaController.deleteQueue(queueId: Long) =
    sendCustomCommand(
        SessionCommand(SERVICE_QB_DEL, Bundle.EMPTY).apply {
            customExtras.putLong("queueId", queueId)
        }, Bundle.EMPTY
    )

fun MediaController.reorderQueue(from: Int, to: Int) =
    sendCustomCommand(
        SessionCommand(SERVICE_QB_REORDER, Bundle.EMPTY).apply {
            customExtras.putInt("from", from)
            customExtras.putInt("to", to)
        }, Bundle.EMPTY
    )

fun MediaController.renameQueue(queueId: Long, title: String, dryRun: Boolean): Boolean =
    sendCustomCommand(
        SessionCommand(SERVICE_QB_RENAME_QUEUE, Bundle.EMPTY).apply {
            customExtras.putLong("queueId", queueId)
            customExtras.putString("title", title)
            customExtras.putBoolean("dryRun", dryRun)
        }, Bundle.EMPTY
    ).get().extras.run {
        if (containsKey("status"))
            getBoolean("status")
        else throw IllegalArgumentException("expected status to be set")
    }

fun MediaController.age() {
    sendCustomCommand(SessionCommand(SERVICE_QB_AGE, Bundle.EMPTY), Bundle.EMPTY)
}

fun Tracks.getFirstSelectedTrackFormatByType(type: @C.TrackType Int): Format? {
    for (i in groups) {
        if (i.type == type) {
            for (j in 0..<i.length) {
                if (i.isTrackSelected(j)) {
                    return i.getTrackFormat(j)
                }
            }
        }
    }
    return null
}

// https://twitter.com/Piwai/status/1529510076196630528
fun Handler.postAtFrontOfQueueAsync(callback: Runnable) {
    sendMessageAtFrontOfQueue(Message.obtain(this, callback).apply {
        isAsynchronous = true
    })
}

fun View.enableEdgeToEdgePaddingListener(
    ime: Boolean = false, top: Boolean = false,
    extra: ((Insets) -> Unit)? = null
) {
    if (fitsSystemWindows) throw IllegalArgumentException("must have fitsSystemWindows disabled")
    if (this is AppBarLayout) {
        if (ime) throw IllegalArgumentException("AppBarLayout must have ime flag disabled")
        // AppBarLayout fitsSystemWindows does not handle left/right for a good reason, it has
        // to be applied to children to look good; we rewrite fitsSystemWindows in a way mostly specific
        // to Gramophone to support shortEdges displayCutout
        val collapsingToolbarLayout =
            children.find { it is CollapsingToolbarLayout } as CollapsingToolbarLayout?
        collapsingToolbarLayout?.let {
            // The CollapsingToolbarLayout mustn't consume insets, we handle padding here anyway
            ViewCompat.setOnApplyWindowInsetsListener(it) { _, insets -> insets }
        }
        val expandedTitleMarginStart = collapsingToolbarLayout?.expandedTitleMarginStart
        val expandedTitleMarginEnd = collapsingToolbarLayout?.expandedTitleMarginEnd
        ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
            val cutoutAndBars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars()
                        or WindowInsetsCompat.Type.displayCutout()
            )
            (v as AppBarLayout).children.forEach {
                if (it is CollapsingToolbarLayout) {
                    val es = expandedTitleMarginStart!! + if (it.layoutDirection
                        == View.LAYOUT_DIRECTION_LTR
                    ) cutoutAndBars.left else cutoutAndBars.right
                    if (es != it.expandedTitleMarginStart) it.expandedTitleMarginStart = es
                    val ee = expandedTitleMarginEnd!! + if (it.layoutDirection
                        == View.LAYOUT_DIRECTION_RTL
                    ) cutoutAndBars.left else cutoutAndBars.right
                    if (ee != it.expandedTitleMarginEnd) it.expandedTitleMarginEnd = ee
                }
                it.setPadding(cutoutAndBars.left, 0, cutoutAndBars.right, 0)
            }
            v.setPadding(0, cutoutAndBars.top, 0, 0)
            val i = insets.getInsetsIgnoringVisibility(
                WindowInsetsCompat.Type.systemBars()
                        or WindowInsetsCompat.Type.displayCutout()
            )
            extra?.invoke(cutoutAndBars)
            return@setOnApplyWindowInsetsListener WindowInsetsCompat.Builder(insets)
                .setInsets(
                    WindowInsetsCompat.Type.systemBars()
                            or WindowInsetsCompat.Type.displayCutout(),
                    Insets.of(cutoutAndBars.left, 0, cutoutAndBars.right, cutoutAndBars.bottom)
                )
                .setInsetsIgnoringVisibility(
                    WindowInsetsCompat.Type.systemBars()
                            or WindowInsetsCompat.Type.displayCutout(),
                    Insets.of(i.left, 0, i.right, i.bottom)
                )
                .build()
        }
    } else {
        val pl = paddingLeft
        val pt = paddingTop
        val pr = paddingRight
        val pb = paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
            val mask = WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout() or
                    if (ime) WindowInsetsCompat.Type.ime() else 0
            val i = insets.getInsets(mask)
            val pbsp = (context as? MainActivity)?.playerBottomSheet?.getBottomPadding() ?: 0
            v.setPadding(
                pl + i.left, pt + (if (top) i.top else 0), pr + i.right,
                pb + max(i.bottom, pbsp)
            )
            extra?.invoke(i)
            return@setOnApplyWindowInsetsListener insets
        }
    }
}

data class Margin(var left: Int, var top: Int, var right: Int, var bottom: Int) {
    companion object {
        @Suppress("NOTHING_TO_INLINE")
        internal inline fun fromLayoutParams(marginLayoutParams: MarginLayoutParams): Margin {
            return Margin(
                marginLayoutParams.leftMargin, marginLayoutParams.topMargin,
                marginLayoutParams.rightMargin, marginLayoutParams.bottomMargin
            )
        }
    }

    @Suppress("NOTHING_TO_INLINE")
    internal inline fun apply(marginLayoutParams: MarginLayoutParams) {
        marginLayoutParams.updateMargins(left, top, right, bottom)
    }
}

fun View.updateMargin(
    block: Margin.() -> Unit
) {
    val oldMargin = Margin.fromLayoutParams(layoutParams as MarginLayoutParams)
    val newMargin = oldMargin.copy().also { it.block() }
    if (oldMargin != newMargin) {
        updateLayoutParams<MarginLayoutParams> {
            newMargin.apply(this)
        }
    }
}

// enableEdgeToEdge() without enforcing contrast, magic based on androidx EdgeToEdge.kt
fun ComponentActivity.enableEdgeToEdgeProperly() {
    if ((resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
        Configuration.UI_MODE_NIGHT_YES
    ) {
        enableEdgeToEdge(navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT))
    } else {
        val darkScrim = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
        enableEdgeToEdge(navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, darkScrim))
    }
}

// Pitfall: WindowInsetsCompat.Builder(insets) mutates the platform insets
fun WindowInsetsCompat.clone(): WindowInsetsCompat =
    WindowInsetsCompat.toWindowInsetsCompat(WindowInsets(toWindowInsets()))

fun Context.supportsWideScreen() : Boolean {
    val config = resources.configuration
    return config.screenWidthDp >= 780
}

val Context.gramophoneApplication
    get() = this.applicationContext as GramophoneApplication

/*
fun AppWidgetManager.createWidgetInSizes(appWidgetId: Int, creator: (SizeF?) -> RemoteViews): RemoteViews {
    val sizes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        BundleCompat.getParcelableArrayList<SizeF>(
            getAppWidgetOptions(appWidgetId),
            AppWidgetManager.OPTION_APPWIDGET_SIZES,
            SizeF::class.java
        ).let { if (it.isNullOrEmpty()) null else it }
    } else {
        null
    }
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !sizes.isNullOrEmpty()) {
        RemoteViews(sizes.associateWith(creator))
    } else creator(null)
}
*/

// the whole point of this function is to do literally nothing at all (but without impacting
// performance) in release builds and ignore StrictMode violations in debug builds
inline fun <reified T> allowDiskAccessInStrictMode(doIt: () -> T): T {
    return if (BuildConfig.DEBUG) {
        if (Looper.getMainLooper() != Looper.myLooper()) {
            throw IllegalStateException("allowDiskAccessInStrictMode() on wrong thread")
        } else {
            val policy = StrictMode.allowThreadDiskReads()
            try {
                StrictMode.allowThreadDiskWrites()
                doIt()
            } finally {
                StrictMode.setThreadPolicy(policy)
            }
        }
    } else doIt()
}

inline fun <reified T> SharedPreferences.use(
    doIt: SharedPreferences.() -> T
): T {
    return allowDiskAccessInStrictMode { doIt() }
}

@Suppress("NOTHING_TO_INLINE")
inline fun Context.hasAudioPermission() =
    hasScopedStorageWithMediaTypes() && ContextCompat.checkSelfPermission(
        this,
        Manifest.permission.READ_MEDIA_AUDIO
    ) == PackageManager.PERMISSION_GRANTED ||
            (!hasScopedStorageV2() && ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED) ||
            (!hasScopedStorageWithMediaTypes() && ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.READ_EXTERNAL_STORAGE
            ) == PackageManager.PERMISSION_GRANTED)

// use below functions if accessing from UI thread only
@Suppress("NOTHING_TO_INLINE")
@Contract(value = "_,!null->!null")
inline fun SharedPreferences.getStringStrict(key: String, defValue: String?): String? {
    return use { getString(key, defValue) }
}

@Suppress("NOTHING_TO_INLINE")
inline fun SharedPreferences.getIntStrict(key: String, defValue: Int): Int {
    return use { getInt(key, defValue) }
}

@Suppress("NOTHING_TO_INLINE")
inline fun SharedPreferences.getBooleanStrict(key: String, defValue: Boolean): Boolean {
    return use { getBoolean(key, defValue) }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
fun Context.hasImagePermission() =
    checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) ==
            PackageManager.PERMISSION_GRANTED

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
fun Context.hasNotificationPermission() =
    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

@Suppress("NOTHING_TO_INLINE")
inline fun needsMissingOnDestroyCallWorkarounds(): Boolean =
    Build.VERSION.SDK_INT == Build.VERSION_CODES.UPSIDE_DOWN_CAKE

@Suppress("NOTHING_TO_INLINE")
inline fun needsManualSnackBarInset(): Boolean =
    Build.VERSION.SDK_INT <= Build.VERSION_CODES.P

@Suppress("NOTHING_TO_INLINE")
inline fun hasOsClipboardDialog(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

@Suppress("NOTHING_TO_INLINE")
inline fun supportsNotificationPermission(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

@Suppress("NOTHING_TO_INLINE")
inline fun hasImprovedMediaStore(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

@Suppress("NOTHING_TO_INLINE")
inline fun hasScopedStorageV2(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

@Suppress("NOTHING_TO_INLINE")
inline fun hasScopedStorageV1(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

@Suppress("NOTHING_TO_INLINE")
inline fun hasRenderNodes(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

@Suppress("NOTHING_TO_INLINE")
inline fun hasScopedStorageWithMediaTypes(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

@Suppress("NOTHING_TO_INLINE")
inline fun mayThrowForegroundServiceStartNotAllowed(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2

@Suppress("NOTHING_TO_INLINE")
inline fun mayThrowForegroundServiceStartNotAllowedMiui(): Boolean =
    Build.MANUFACTURER.lowercase() == "xiaomi" &&
            Build.VERSION.SDK_INT == Build.VERSION_CODES.TIRAMISU

operator fun PaddingValues.plus(other: PaddingValues): PaddingValues = PaddingValues(
    start = this.calculateStartPadding(LayoutDirection.Ltr) +
            other.calculateStartPadding(LayoutDirection.Ltr),
    top = this.calculateTopPadding() + other.calculateTopPadding(),
    end = this.calculateEndPadding(LayoutDirection.Ltr) +
            other.calculateEndPadding(LayoutDirection.Ltr),
    bottom = this.calculateBottomPadding() + other.calculateBottomPadding(),
)

/**
 * Assign a title to a queue by embedding it into the first media item's mediaId. For use where
 * Media Session commands are unavailable. Use SERVICE_SET_MEDIA_ITEMS_SEAMLESSLY where possible.
 * If no title is given, no changes are made..
 */
fun queueWithTitle(mediaItems: List<MediaItem>, mqTitle: String?): List<MediaItem> {
    if (!Flags.MQ_PREVIEW || mediaItems.isEmpty() || mqTitle == null) return mediaItems
    val firstMediaItem = mediaItems.first()
//    if (firstMediaItem.mediaId.startsWith("mq_title")) {
//        Log.d("queueWithTitle", "we have a title already, id: ${firstMediaItem.mediaId}")
//    }
    val newFirstMediaItem = firstMediaItem.buildUpon()
        .setMediaId("mq_title:$mqTitle:"+firstMediaItem.mediaId)
        .build()
    return listOf(newFirstMediaItem) + mediaItems.drop(1)
}

/**
 * Parse the queue title and the media id from a media item.
 */
fun parseQueueTitle(mediaItem: MediaItem): Pair<String, String?> {
    return if (mediaItem.mediaId.startsWith("mq_title")) {
        var title = mediaItem.mediaId.substringAfter("mq_title:")
        val mediaId = title.substringAfter(":")
        title = title.substringBefore(":")
        Pair(mediaId, title)
    } else {
        Pair(mediaItem.mediaId, null)
    }
}

fun ContentResolver.queryWithPending(uri: Uri, projection: Array<String>, selection: String?,
                                     selectionArgs: Array<String>?, sortOrder: String?,
                                     limit: Int? = null, offset: Int? = null,
                                     cancellationSignal: CancellationSignal? = null): Cursor? {
    return if (hasScopedStorageV1()) {
        query(if (hasImprovedMediaStore()) uri else @Suppress("deprecation")
        MediaStore.setIncludePending(uri), projection, Bundle().apply {
            if (selection != null)
                putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
            if (selectionArgs != null)
                putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, selectionArgs)
            if (sortOrder != null)
                putString(ContentResolver.QUERY_ARG_SQL_SORT_ORDER, sortOrder)
            if (limit != null)
                putInt(ContentResolver.QUERY_ARG_LIMIT, limit)
            if (offset != null)
                putInt(ContentResolver.QUERY_ARG_OFFSET, offset)
            if (hasImprovedMediaStore())
                putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
        }, cancellationSignal)
    } else {
        val sortOrder = when {
            limit != null && sortOrder != null && offset == null -> "$sortOrder LIMIT $limit"
            limit != null && sortOrder != null -> "$sortOrder LIMIT $limit OFFSET $offset"
            offset != null && sortOrder != null -> "$sortOrder OFFSET $offset"
            offset != null -> "OFFSET $offset"
            limit != null -> "LIMIT $limit"
            else -> sortOrder
        }
        query(uri, projection, selection, selectionArgs, sortOrder, cancellationSignal)
    }
}

@SuppressLint("PrivateApi")
fun getSystemProperty(key: String): String? {
    return try {
        val clz = Class.forName("android.os.SystemProperties")
        val get = clz.getMethod("get", String::class.java)
        get.invoke(null, key) as String
    } catch (e: Exception) {
        null
    }
}
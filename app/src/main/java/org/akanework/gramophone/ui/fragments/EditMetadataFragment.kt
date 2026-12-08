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

package org.akanework.gramophone.ui.fragments

import android.app.Activity
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import coil3.load
import coil3.imageLoader
import coil3.request.crossfade
import coil3.request.error
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.appbar.MaterialToolbar
import com.google.android.material.button.MaterialButton
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.akanework.gramophone.R
import org.akanework.gramophone.logic.enableEdgeToEdgePaddingListener
import org.akanework.gramophone.logic.getFile
import org.akanework.gramophone.logic.metadata.ArtworkPayload
import org.akanework.gramophone.logic.metadata.SongMetadataDraft
import org.akanework.gramophone.logic.metadata.TagManager
import org.akanework.gramophone.logic.toMediaStoreId
import org.akanework.gramophone.logic.ui.placeholderScaleToFit
import org.nift4.mediastorecompat.MediaStoreCompat

/**
 * Editor for the tags of a single song.
 *
 * The tags are written into the audio file itself (not into a side database), so every other
 * app and the system media scanner see the new values as well. Only the tag/container blocks
 * are rewritten: the encoded audio is copied byte for byte and is never re-encoded.
 */
class EditMetadataFragment : BaseFragment(false) {

    private lateinit var titleLayout: TextInputLayout
    private lateinit var titleInput: TextInputEditText
    private lateinit var artistInput: TextInputEditText
    private lateinit var albumInput: TextInputEditText
    private lateinit var albumArtistInput: TextInputEditText
    private lateinit var genreInput: TextInputEditText
    private lateinit var yearInput: TextInputEditText
    private lateinit var trackInput: TextInputEditText
    private lateinit var discInput: TextInputEditText
    private lateinit var composerInput: TextInputEditText
    private lateinit var commentInput: TextInputEditText
    private lateinit var artworkPreview: ImageView
    private lateinit var saveButton: MaterialButton

    private var pendingArtwork: ArtworkPayload? = null
    private var removeArtwork = false
    private var saving = false

    /**
     * Whether the old comment was read from the file. When it is not known (Android 11+ hides
     * the tags of a file until a write request was granted), an empty field must not delete it.
     */
    private var commentKnown = false

    private val pickArtwork: ActivityResultLauncher<PickVisualMediaRequest> =
        registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri == null) return@registerForActivityResult
            loadPickedArtwork(uri)
        }

    private val writeRequest: ActivityResultLauncher<IntentSenderRequest> =
        registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                performSave()
            } else {
                saving = false
                setSavingUi(false)
                showMessage(getString(R.string.edit_metadata_write_denied))
            }
        }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val rootView = inflater.inflate(R.layout.fragment_edit_metadata, container, false)
        rootView.findViewById<AppBarLayout>(R.id.appbarlayout).enableEdgeToEdgePaddingListener()
        rootView.findViewById<View>(R.id.scrollView).enableEdgeToEdgePaddingListener()
        rootView.findViewById<MaterialToolbar>(R.id.topAppBar).setNavigationOnClickListener {
            requireActivity().supportFragmentManager.popBackStack()
        }

        titleLayout = rootView.findViewById(R.id.title_layout)
        titleInput = rootView.findViewById(R.id.title)
        artistInput = rootView.findViewById(R.id.artist)
        albumInput = rootView.findViewById(R.id.album)
        albumArtistInput = rootView.findViewById(R.id.album_artist)
        genreInput = rootView.findViewById(R.id.genre)
        yearInput = rootView.findViewById(R.id.year)
        trackInput = rootView.findViewById(R.id.track)
        discInput = rootView.findViewById(R.id.disc)
        composerInput = rootView.findViewById(R.id.composer)
        commentInput = rootView.findViewById(R.id.comment)
        artworkPreview = rootView.findViewById(R.id.artwork_preview)
        saveButton = rootView.findViewById(R.id.save)

        rootView.findViewById<MaterialButton>(R.id.choose_artwork).setOnClickListener {
            pickArtwork.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        }
        rootView.findViewById<MaterialButton>(R.id.remove_artwork).setOnClickListener {
            pendingArtwork = null
            removeArtwork = true
            artworkPreview.setImageResource(R.drawable.ic_default_cover)
        }
        saveButton.setOnClickListener {
            onSaveClicked()
        }
        return rootView
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val id = requireArguments().getString("Id")?.toMediaStoreId()
        if (id == null) {
            parentFragmentManager.popBackStack()
            return
        }
        viewLifecycleOwner.lifecycleScope.launch {
            val mediaItem = mainActivity.reader.idMapFlow.first()[id]
            if (mediaItem == null) {
                showMessage(getString(R.string.edit_metadata_song_not_found))
                return@launch
            }
            bindMediaItem(mediaItem)
        }
    }

    private fun bindMediaItem(mediaItem: MediaItem) {
        val metadata = mediaItem.mediaMetadata
        titleInput.setText(metadata.title?.toString().orEmpty())
        artistInput.setText(metadata.artist?.toString().orEmpty())
        albumInput.setText(metadata.albumTitle?.toString().orEmpty())
        albumArtistInput.setText(metadata.albumArtist?.toString().orEmpty())
        genreInput.setText(metadata.genre?.toString().orEmpty())
        yearInput.setText((metadata.releaseYear ?: metadata.recordingYear)?.toString().orEmpty())
        trackInput.setText(metadata.trackNumber?.toString().orEmpty())
        discInput.setText(metadata.discNumber?.toString().orEmpty())
        composerInput.setText(metadata.composer?.toString().orEmpty())
        artworkPreview.load(metadata.artworkUri) {
            placeholderScaleToFit(R.drawable.ic_default_cover)
            crossfade(true)
            error(R.drawable.ic_default_cover)
        }
        if (!TagManager.isFormatSupported(mediaItem.getFile()?.name)) {
            saveButton.isEnabled = false
            showMessage(getString(R.string.edit_metadata_unsupported_format))
        }
        // The comment is not part of MediaMetadata, so it has to be read from the file. On
        // Android 11+ that only works when the file path is readable; if it is not, the field
        // stays empty and saving keeps the old comment instead of deleting it.
        viewLifecycleOwner.lifecycleScope.launch {
            val fromFile = TagManager.read(mediaItem.getFile()) ?: return@launch
            commentKnown = true
            commentInput.setText(fromFile.comment)
        }
    }

    private fun loadPickedArtwork(uri: Uri) {
        val context = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val payload = TagManager.readArtwork(context, uri)
            if (payload == null) {
                showMessage(getString(R.string.edit_metadata_artwork_failed))
                return@launch
            }
            pendingArtwork = payload
            removeArtwork = false
            val bitmap = BitmapFactory.decodeByteArray(payload.bytes, 0, payload.bytes.size)
            if (bitmap != null) artworkPreview.setImageBitmap(bitmap)
        }
    }

    private fun onSaveClicked() {
        if (saving) return
        val title = titleInput.text?.toString()?.trim().orEmpty()
        if (title.isEmpty()) {
            titleLayout.error = getString(R.string.edit_metadata_title_required)
            return
        }
        titleLayout.error = null
        val id = requireArguments().getString("Id")?.toMediaStoreId() ?: return
        val context = context ?: return
        saving = true
        setSavingUi(true)
        viewLifecycleOwner.lifecycleScope.launch {
            val mediaItem = mainActivity.reader.idMapFlow.first()[id]
            val uri = mediaItem?.localConfiguration?.uri
            if (mediaItem == null || uri == null) {
                saving = false
                setSavingUi(false)
                showMessage(getString(R.string.edit_metadata_song_not_found))
                return@launch
            }
            // Android 11+ requires a one-time system grant before the file can be modified.
            val token = withContext(Dispatchers.IO) {
                try {
                    MediaStoreCompat.needRequestBytesWrite(context, uri)
                } catch (e: Exception) {
                    null
                }
            }
            if (token != null) {
                try {
                    val pendingIntent = MediaStoreCompat.createWriteRequest(context, listOf(token))
                    writeRequest.launch(
                        IntentSenderRequest.Builder(pendingIntent.intentSender).build()
                    )
                } catch (e: Exception) {
                    saving = false
                    setSavingUi(false)
                    showMessage(
                        getString(R.string.edit_metadata_write_failed, e.message.orEmpty())
                    )
                }
                return@launch
            }
            performSave(mediaItem)
        }
    }

    private fun collectDraft(): SongMetadataDraft {
        val comment = commentInput.text?.toString()?.trim().orEmpty()
        return SongMetadataDraft(
            title = titleInput.text?.toString()?.trim().orEmpty(),
            artist = artistInput.text?.toString()?.trim().orEmpty(),
            album = albumInput.text?.toString()?.trim().orEmpty(),
            albumArtist = albumArtistInput.text?.toString()?.trim().orEmpty(),
            genre = genreInput.text?.toString()?.trim().orEmpty(),
            year = yearInput.text?.toString()?.trim().orEmpty(),
            track = trackInput.text?.toString()?.trim().orEmpty(),
            disc = discInput.text?.toString()?.trim().orEmpty(),
            composer = composerInput.text?.toString()?.trim().orEmpty(),
            // Null means "do not touch the old comment", which is only used when it could not
            // be read and the user did not type anything.
            comment = if (commentKnown) comment else comment.takeIf { it.isNotEmpty() },
        )
    }

    private fun performSave(knownItem: MediaItem? = null) {
        val id = requireArguments().getString("Id")?.toMediaStoreId() ?: return
        val context = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val mediaItem = knownItem ?: mainActivity.reader.idMapFlow.first()[id]
            val uri = mediaItem?.localConfiguration?.uri
            if (mediaItem == null || uri == null) {
                saving = false
                setSavingUi(false)
                showMessage(getString(R.string.edit_metadata_song_not_found))
                return@launch
            }
            val result = TagManager.write(
                context = context.applicationContext,
                contentUri = uri,
                file = mediaItem.getFile(),
                draft = collectDraft(),
                artwork = pendingArtwork,
                removeArtwork = removeArtwork,
            )
            saving = false
            setSavingUi(false)
            result.fold(
                onSuccess = {
                    showMessage(getString(R.string.edit_metadata_saved))
                    refreshLibrary()
                },
                onFailure = { e ->
                    showMessage(
                        getString(
                            R.string.edit_metadata_write_failed,
                            e.message ?: e.javaClass.simpleName
                        )
                    )
                }
            )
        }
    }

    /**
     * Reloads the library so that the edited song shows the new metadata everywhere
     * (songs list, albums, artists, now playing queue and the recap).
     */
    private fun refreshLibrary() {
        val context = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            // The old cover may still be in the image cache under the same URI.
            context.imageLoader.memoryCache?.clear()
            withContext(Dispatchers.IO) {
                try {
                    mainActivity.reader.refresh()
                } catch (_: Exception) {
                }
            }
            // The song now has metadata, so it does not belong to the reminder anymore.
            mainActivity.refreshMetadataHealth()
        }
    }

    private fun showMessage(message: String) {
        val view = view ?: return
        Snackbar.make(view, message, Snackbar.LENGTH_LONG).show()
    }

    private fun setSavingUi(saving: Boolean) {
        saveButton.isEnabled = !saving
        saveButton.text = getString(
            if (saving) R.string.edit_metadata_saving else R.string.save
        )
    }
}

package app.adrate.ui.admin

import app.adrate.util.Website
import androidx.compose.ui.focus.onFocusChanged
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.toRoute
import app.adrate.AppContainer
import app.adrate.R
import app.adrate.data.AdUploader
import app.adrate.data.AdminRepository
import app.adrate.data.Catalog
import app.adrate.data.RpcError
import app.adrate.data.attempt
import app.adrate.player.UploadValidator
import app.adrate.player.VideoMetadata
import app.adrate.ui.common.BackButton
import app.adrate.ui.common.Labels
import app.adrate.ui.common.Load
import app.adrate.ui.common.LoadContent
import app.adrate.ui.common.appViewModel
import app.adrate.ui.navigation.AdEditorRoute
import app.adrate.util.formatDuration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

data class EditorForm(
    val title: String = "",
    val brand: String = "",
    val description: String = "",
    val category: String = "other",
    val pointsReward: String = "10",
    val maxRewarded: String = "",
    val website: String = "",
    val isActive: Boolean = false,
) {
    val points: Int? get() = pointsReward.toIntOrNull()?.takeIf { it in 0..1000 }
    val maxRewardedValue: Int? get() = maxRewarded.toIntOrNull()?.takeIf { it > 0 }
    val maxRewardedValid: Boolean get() = maxRewarded.isBlank() || maxRewardedValue != null
    val websiteParsed: Website.Parsed get() = Website.parse(website)
    val websiteValid: Boolean get() = websiteParsed != Website.Parsed.Invalid
    /** What is saved: https added, host in lower case; null for none. */
    val websiteUrl: String? get() = (websiteParsed as? Website.Parsed.Valid)?.url
    val valid: Boolean
        get() = title.isNotBlank() && title.length <= 100 && brand.isNotBlank() && brand.length <= 60 &&
            points != null && maxRewardedValid && websiteValid
}

/** The picked file and what the validator says about it (new ads only). */
data class PickedVideo(val uri: Uri, val metadata: VideoMetadata, val check: UploadValidator.Result)

class AdEditorViewModel(private val container: AppContainer, handle: SavedStateHandle) : ViewModel() {
    val adId: String? = handle.toRoute<AdEditorRoute>().adId
    val isNew: Boolean get() = adId == null

    private val formState = MutableStateFlow(EditorForm())
    val form: StateFlow<EditorForm> = formState
    private val loadState = MutableStateFlow<Load<Unit>>(if (adId == null) Load.Ready(Unit) else Load.Loading)
    val load: StateFlow<Load<Unit>> = loadState
    private val videoState = MutableStateFlow<PickedVideo?>(null)
    val video: StateFlow<PickedVideo?> = videoState
    private val busyState = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = busyState
    private val errorState = MutableStateFlow(0)
    val errorRes: StateFlow<Int> = errorState
    private val doneState = MutableStateFlow(false)

    /** True once the ad is saved (edit) or its upload has started (new); the screen then closes. */
    val done: StateFlow<Boolean> = doneState
    val uploadRunning: Boolean get() = container.uploader.state.value is AdUploader.State.Uploading

    init {
        if (adId != null) load()
    }

    fun load() {
        val id = adId ?: return
        viewModelScope.launch {
            loadState.value = Load.Loading
            attempt { container.ads.ad(id) }
                .onSuccess { ad ->
                    formState.value = EditorForm(
                        title = ad.title,
                        brand = ad.brand,
                        description = ad.description.orEmpty(),
                        category = ad.category,
                        pointsReward = ad.pointsReward.toString(),
                        maxRewarded = ad.maxRewardedRatings?.toString().orEmpty(),
                        website = ad.websiteUrl.orEmpty(),
                        isActive = ad.isActive,
                    )
                    loadState.value = Load.Ready(Unit)
                }
                .onFailure { loadState.value = Load.Error(RpcError.messageRes(it)) }
        }
    }

    fun update(change: (EditorForm) -> EditorForm) = formState.update(change)

    fun pick(context: Context, uri: Uri) {
        viewModelScope.launch {
            busyState.value = true
            errorState.value = 0
            val metadata = withContext(Dispatchers.IO) { VideoMetadata.read(context.applicationContext, uri) }
            if (metadata == null) {
                videoState.value = null
                errorState.value = R.string.editor_video_unreadable
            } else {
                val check = UploadValidator.check(metadata.mimeType, metadata.hasVideo, metadata.durationMs, metadata.sizeBytes)
                videoState.value = PickedVideo(uri, metadata, check)
            }
            busyState.value = false
        }
    }

    fun save() {
        val f = formState.value
        if (!f.valid || busyState.value) return
        val id = adId
        if (id == null) {
            val v = videoState.value ?: return
            if (!v.check.ok || uploadRunning) return
            container.uploader.start(
                AdUploader.NewAd(
                    uri = v.uri,
                    metadata = v.metadata,
                    title = f.title,
                    brand = f.brand,
                    description = f.description,
                    category = f.category,
                    pointsReward = f.points ?: 0,
                    maxRewardedRatings = f.maxRewardedValue,
                    websiteUrl = f.websiteUrl,
                ),
            )
            doneState.value = true
            return
        }
        viewModelScope.launch {
            busyState.value = true
            errorState.value = 0
            attempt {
                container.admin.updateAd(
                    id,
                    AdminRepository.AdUpdate(
                        title = f.title.trim(),
                        brand = f.brand.trim(),
                        description = f.description.trim().takeIf { it.isNotEmpty() },
                        category = f.category,
                        pointsReward = f.points ?: 0,
                        maxRewardedRatings = f.maxRewardedValue,
                        websiteUrl = f.websiteUrl,
                        isActive = f.isActive,
                    ),
                )
            }.onSuccess { doneState.value = true }
                .onFailure { errorState.value = RpcError.messageRes(it) }
            busyState.value = false
        }
    }
}

/** New ad (pick an MP4, fill in, upload) or edit an existing one (SPEC §11.2). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdEditorScreen(onBack: () -> Unit, onPreview: (String) -> Unit) {
    val vm = appViewModel { c, h -> AdEditorViewModel(c, h) }
    val form by vm.form.collectAsStateWithLifecycle()
    val load by vm.load.collectAsStateWithLifecycle()
    val video by vm.video.collectAsStateWithLifecycle()
    val busy by vm.busy.collectAsStateWithLifecycle()
    val errorRes by vm.errorRes.collectAsStateWithLifecycle()
    val done by vm.done.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.pick(context, uri)
    }
    LaunchedEffect(done) { if (done) onBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (vm.isNew) R.string.admin_new_ad else R.string.editor_edit_title)) },
                navigationIcon = { BackButton(onBack) },
                actions = {
                    vm.adId?.let { id ->
                        TextButton(onClick = { onPreview(id) }) { Text(stringResource(R.string.admin_preview)) }
                    }
                },
            )
        },
    ) { padding ->
        LoadContent(load, onRetry = vm::load, modifier = Modifier.padding(padding)) {
            Column(
                Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            ) {
                if (vm.isNew) {
                    VideoSection(video, busy) {
                        picker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.SingleMimeType("video/mp4")),
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
                Fields(form, vm::update)
                if (!vm.isNew) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.editor_active), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                stringResource(R.string.editor_active_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = form.isActive, onCheckedChange = { v -> vm.update { it.copy(isActive = v) } })
                    }
                } else {
                    Text(
                        stringResource(R.string.editor_new_inactive_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                if (errorRes != 0) {
                    Spacer(Modifier.height(8.dp))
                    Text(stringResource(errorRes), color = MaterialTheme.colorScheme.error)
                }
                Spacer(Modifier.height(16.dp))
                val canSave = form.valid && !busy && (!vm.isNew || (video?.check?.ok == true && !vm.uploadRunning))
                Button(onClick = vm::save, enabled = canSave, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    if (busy && !vm.isNew) {
                        CircularProgressIndicator(Modifier.width(20.dp).height(20.dp), strokeWidth = 2.dp)
                    } else {
                        Text(stringResource(if (vm.isNew) R.string.editor_upload else R.string.action_save))
                    }
                }
                if (vm.isNew && vm.uploadRunning) {
                    Text(
                        stringResource(R.string.editor_upload_running),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun VideoSection(video: PickedVideo?, busy: Boolean, onPick: () -> Unit) {
    Text(stringResource(R.string.editor_video), style = MaterialTheme.typography.titleMedium)
    Text(
        stringResource(
            R.string.editor_video_rules,
            UploadValidator.MIN_DURATION_MS / 1000,
            UploadValidator.MAX_DURATION_MS / 1000,
            UploadValidator.MAX_BYTES / (1024 * 1024),
        ),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(8.dp))
    if (video != null) {
        val bitmap = remember(video.metadata) {
            android.graphics.BitmapFactory.decodeByteArray(video.metadata.thumbnailJpeg, 0, video.metadata.thumbnailJpeg.size)
        }
        if (bitmap != null) {
            Image(
                bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f),
            )
        }
        val m = video.metadata
        Text(
            listOfNotNull(
                formatDuration(m.durationMs),
                if (m.width != null && m.height != null) "${m.width}×${m.height}" else null,
                if (m.sizeBytes >= 0) String.format(Locale.ROOT, "%.1f MB", m.sizeBytes / (1024.0 * 1024.0)) else null,
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(top = 4.dp),
        )
        video.check.problems.forEach { p ->
            Text(stringResource(problemText(p)), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (video.check.largeFileWarning) {
            Text(
                stringResource(R.string.editor_large_file),
                color = MaterialTheme.colorScheme.tertiary,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Spacer(Modifier.height(8.dp))
    }
    OutlinedButton(onClick = onPick, enabled = !busy) {
        if (busy) {
            CircularProgressIndicator(Modifier.width(18.dp).height(18.dp), strokeWidth = 2.dp)
        } else {
            Icon(Icons.Filled.VideoLibrary, contentDescription = null)
        }
        Spacer(Modifier.width(8.dp))
        Text(stringResource(if (video == null) R.string.editor_pick_video else R.string.editor_change_video))
    }
}

@StringRes
private fun problemText(p: UploadValidator.Problem): Int = when (p) {
    UploadValidator.Problem.NOT_MP4 -> R.string.editor_problem_not_mp4
    UploadValidator.Problem.NO_VIDEO -> R.string.editor_problem_no_video
    UploadValidator.Problem.TOO_SHORT -> R.string.editor_problem_too_short
    UploadValidator.Problem.TOO_LONG -> R.string.editor_problem_too_long
    UploadValidator.Problem.TOO_BIG -> R.string.editor_problem_too_big
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Fields(form: EditorForm, update: ((EditorForm) -> EditorForm) -> Unit) {
    OutlinedTextField(
        value = form.title,
        onValueChange = { v -> update { it.copy(title = v.take(100)) } },
        label = { Text(stringResource(R.string.editor_title)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = form.brand,
        onValueChange = { v -> update { it.copy(brand = v.take(60)) } },
        label = { Text(stringResource(R.string.editor_brand)) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(8.dp))
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = stringResource(Labels.category(form.category)),
            onValueChange = {},
            readOnly = true,
            label = { Text(stringResource(R.string.editor_category)) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            Catalog.categories.forEach { key ->
                DropdownMenuItem(
                    text = { Text(stringResource(Labels.category(key))) },
                    onClick = {
                        update { it.copy(category = key) }
                        expanded = false
                    },
                )
            }
        }
    }
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = form.description,
        onValueChange = { v -> update { it.copy(description = v.take(Catalog.MAX_TEXT)) } },
        label = { Text(stringResource(R.string.editor_description)) },
        minLines = 2,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        value = form.website,
        onValueChange = { v -> update { it.copy(website = v.take(Website.MAX_LENGTH)) } },
        label = { Text(stringResource(R.string.editor_website)) },
        placeholder = { Text("example.com") },
        isError = !form.websiteValid,
        supportingText = {
            Text(stringResource(if (form.websiteValid) R.string.editor_website_hint else R.string.editor_website_invalid))
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
        modifier = Modifier.fillMaxWidth().onFocusChanged { focus ->
            // Shows what will be saved once the field is left: https added, host in lower case.
            val url = form.websiteUrl
            if (!focus.isFocused && url != null && url != form.website) update { it.copy(website = url) }
        },
    )
    Spacer(Modifier.height(8.dp))
    Row {
        OutlinedTextField(
            value = form.pointsReward,
            onValueChange = { v -> update { it.copy(pointsReward = v.filter(Char::isDigit).take(4)) } },
            label = { Text(stringResource(R.string.editor_points)) },
            isError = form.points == null,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        OutlinedTextField(
            value = form.maxRewarded,
            onValueChange = { v -> update { it.copy(maxRewarded = v.filter(Char::isDigit).take(7)) } },
            label = { Text(stringResource(R.string.editor_budget)) },
            placeholder = { Text(stringResource(R.string.editor_budget_none)) },
            isError = !form.maxRewardedValid,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.weight(1f),
        )
    }
}

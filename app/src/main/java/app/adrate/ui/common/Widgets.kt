package app.adrate.ui.common

import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.net.toUri
import app.adrate.util.Website
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.automirrored.filled.StarHalf
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.Toll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.adrate.AdRateApp
import app.adrate.AppContainer
import app.adrate.R
import app.adrate.ui.theme.StarGold
import coil3.compose.AsyncImage
import androidx.compose.material3.LinearProgressIndicator

/** A ViewModel built from the app's container and the screen's saved state (route arguments). */
@Composable
inline fun <reified VM : ViewModel> appViewModel(crossinline create: (AppContainer, SavedStateHandle) -> VM): VM =
    viewModel { create((this[APPLICATION_KEY] as AdRateApp).container, createSavedStateHandle()) }

/** The container, for composables that need a repository directly. */
@Composable
fun appContainer(): AppContainer = (LocalContext.current.applicationContext as AdRateApp).container

/** Loading state for screens that fetch once. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Error(@StringRes val messageRes: Int) : Load<Nothing>
    data class Ready<T>(val data: T) : Load<T>
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun MessageBox(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Column(
        modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        if (action != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
fun ErrorBox(@StringRes messageRes: Int, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    MessageBox(stringResource(messageRes), modifier, stringResource(R.string.action_retry), onRetry)
}

@Composable
fun <T> LoadContent(state: Load<T>, onRetry: () -> Unit, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    when (state) {
        Load.Loading -> LoadingBox(modifier)
        is Load.Error -> ErrorBox(state.messageRes, onRetry, modifier)
        is Load.Ready -> content(state.data)
    }
}

@Composable
fun BackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
    }
}

/** Tappable 1-5 stars. */
@Composable
fun StarRatingInput(stars: Int, onChange: (Int) -> Unit, modifier: Modifier = Modifier, size: Dp = 48.dp) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (i in 1..5) {
            val label = pluralStringResource(R.plurals.stars, i, i)
            Icon(
                imageVector = if (i <= stars) Icons.Filled.Star else Icons.Outlined.StarOutline,
                contentDescription = null,
                tint = if (i <= stars) StarGold else MaterialTheme.colorScheme.outline,
                modifier = Modifier
                    .size(size)
                    .clip(CircleShape)
                    .clickable { onChange(i) }
                    .semantics { contentDescription = label },
            )
        }
    }
}

/** Read-only stars, with halves for averages. */
@Composable
fun StarsDisplay(value: Double, modifier: Modifier = Modifier, size: Dp = 16.dp) {
    Row(modifier) {
        for (i in 1..5) {
            val icon = when {
                value >= i - 0.25 -> Icons.Filled.Star
                value >= i - 0.75 -> Icons.AutoMirrored.Filled.StarHalf
                else -> Icons.Outlined.StarOutline
            }
            Icon(icon, contentDescription = null, tint = StarGold, modifier = Modifier.size(size))
        }
    }
}

/** "1 point", "5 points" (Serbian has three plural forms, so this is a plural resource). */
@Composable
fun pointsText(points: Long): String = pluralStringResource(R.plurals.points, points.pluralQuantity(), points)

/** Plural rules look at the last digits only, so large values keep the right form. */
fun Long.pluralQuantity(): Int = if (this in Int.MIN_VALUE..Int.MAX_VALUE) toInt() else (this % 1_000_000).toInt()

@Composable
fun PointsBadge(points: Long, modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Toll, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(
                pointsText(points),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
fun Thumbnail(url: String, modifier: Modifier = Modifier) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier.clip(RoundedCornerShape(12.dp)).background(Color.Black.copy(alpha = 0.08f)),
    )
}

@Composable
fun Avatar(name: String, url: String?, modifier: Modifier = Modifier, size: Dp = 36.dp) {
    Box(
        modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            name.firstOrNull()?.uppercase() ?: "?",
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            fontWeight = FontWeight.Bold,
        )
        if (!url.isNullOrBlank()) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

/**
 * A determinate progress bar whose empty part reads as empty: Material 3's default track (secondaryContainer,
 * a strong brown in this theme) and its stop dot made 0 look like a full bar.
 */
@Composable
fun MeterBar(progress: () -> Float, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    LinearProgressIndicator(
        progress = progress,
        modifier = modifier,
        color = color,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
        gapSize = 0.dp,
        drawStopIndicator = {},
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 6.dp),
    )
}

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = false,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(confirm, color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) } },
    )
}

/**
 * The advertiser's website, offered once the ad was watched (SPEC §5). It opens in the browser; [onOpened] counts the
 * visit for the admin's statistics (left out on the admin's own screens).
 */
@Composable
fun VisitSiteButton(url: String, modifier: Modifier = Modifier, compact: Boolean = false, onOpened: () -> Unit = {}) {
    val context = LocalContext.current
    val open: () -> Unit = {
        val intent = Intent(Intent.ACTION_VIEW, url.toUri())
            .addCategory(Intent.CATEGORY_BROWSABLE)
        try {
            context.startActivity(intent)
            onOpened()
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.visit_site_failed, Toast.LENGTH_SHORT).show()
        }
    }
    val content: @Composable () -> Unit = {
        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            stringResource(R.string.visit_site, Website.host(url)),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (compact) TextButton(onClick = open, modifier = modifier) { content() }
    else FilledTonalButton(onClick = open, modifier = modifier) { content() }
}

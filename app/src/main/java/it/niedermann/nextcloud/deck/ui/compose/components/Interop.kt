package it.niedermann.nextcloud.deck.ui.compose.components

import android.graphics.Bitmap
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.bumptech.glide.Glide
import com.bumptech.glide.request.target.CustomTarget
import com.bumptech.glide.request.transition.Transition
import it.niedermann.nextcloud.deck.model.Account
import it.niedermann.nextcloud.deck.model.User
import java.util.Locale

/**
 * Observes a [LiveData] of the existing data layer while this composable is part of the composition and the lifecycle
 * is at least started. Returns <code>null</code> until the first value arrives.
 *
 * Many getters of the view models create a new [LiveData] on every call: wrap them in <code>remember</code>,
 * otherwise every recomposition subscribes again, which causes an endless loop of recompositions.
 */
@Composable
fun <T> LiveData<T>.observeAsState(): State<T?> = observeAsState(null)

@Composable
fun <T> LiveData<T>.observeAsState(initial: T?): State<T?> {
    val lifecycleOwner = LocalLifecycleOwner.current
    val state = remember(this) { mutableStateOf(if (isInitialized) value else initial) }
    DisposableEffect(this, lifecycleOwner) {
        val observer = Observer<T> { state.value = it }
        observe(lifecycleOwner, observer)
        onDispose { removeObserver(observer) }
    }
    return state
}

/**
 * Loads an image with Glide (which handles Single Sign On authenticated URLs of the Nextcloud instance).
 *
 * @return <code>null</code> while loading or if loading failed
 */
@Composable
fun rememberGlideBitmap(model: Any?, width: Dp, height: Dp = width, circleCrop: Boolean = false): ImageBitmap? {
    val context = LocalContext.current
    val widthPx = with(LocalDensity.current) { width.roundToPx() }
    val heightPx = with(LocalDensity.current) { height.roundToPx() }
    var bitmap by remember(model) { mutableStateOf<ImageBitmap?>(null) }
    DisposableEffect(model, widthPx, heightPx) {
        if (model == null) {
            onDispose { }
        } else {
            val target = object : CustomTarget<Bitmap>(widthPx, heightPx) {
                override fun onResourceReady(resource: Bitmap, transition: Transition<in Bitmap>?) {
                    bitmap = resource.asImageBitmap()
                }

                override fun onLoadCleared(placeholder: Drawable?) {
                    bitmap = null
                }
            }
            val request = Glide.with(context.applicationContext).asBitmap().load(model)
            (if (circleCrop) request.circleCrop() else request.centerCrop()).into(target)
            onDispose { Glide.with(context.applicationContext).clear(target) }
        }
    }
    return bitmap
}

/**
 * The avatar of a user of the given account, with the initials as fallback while loading.
 */
@Composable
fun Avatar(account: Account, user: User?, modifier: Modifier = Modifier, size: Dp = 28.dp) {
    val uid = user?.uid
    val sizePx = with(LocalDensity.current) { size.roundToPx() }
    val image = rememberGlideBitmap(if (uid == null) null else account.getAvatarUrl(sizePx, uid), size, circleCrop = true)
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center,
    ) {
        if (image != null) {
            Image(image, contentDescription = user?.displayname, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
        } else {
            Text(
                initials(user?.displayname ?: uid ?: "?"),
                style = MaterialTheme.typography.labelSmall.copy(fontSize = (size.value * 0.38f).sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/**
 * Up to [max] overlapping avatars, the rest as "+n".
 */
@Composable
fun AvatarStack(account: Account, users: List<User>, modifier: Modifier = Modifier, size: Dp = 26.dp, max: Int = 3) {
    if (users.isEmpty()) return
    val shown = users.take(max)
    val rest = users.size - shown.size
    val overlap = size * 0.3f
    val count = shown.size + if (rest > 0) 1 else 0
    Box(modifier.size(width = size * count - overlap * (count - 1), height = size)) {
        shown.forEachIndexed { index, user ->
            Avatar(
                account, user,
                Modifier
                    .offset(x = (size - overlap) * index)
                    .border(2.dp, MaterialTheme.colorScheme.surfaceContainerLowest, CircleShape),
                size,
            )
        }
        if (rest > 0) {
            Box(
                Modifier
                    .offset(x = (size - overlap) * shown.size)
                    .size(size)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .border(2.dp, MaterialTheme.colorScheme.surfaceContainerLowest, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text("+$rest", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun initials(name: String): String = name
    .trim()
    .split(Regex("\\s+"))
    .filter { it.isNotEmpty() }
    .take(2)
    .joinToString("") { it.first().toString() }
    .uppercase(Locale.getDefault())
    .ifEmpty { "?" }

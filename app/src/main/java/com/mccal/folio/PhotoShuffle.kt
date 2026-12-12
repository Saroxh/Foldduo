package com.mccal.folio

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/**
 * Fold Duo: Photo Shuffle, like iOS's. The photos you pick are copied (downscaled) into Fold Duo's own storage, and Home's
 * background moves to the next one on each unlock, every hour or every day. Nothing leaves the phone.
 */
internal object PhotoShuffle {
    /** Moves whenever the photos or the one shown change, so Home reads the picture again. */
    val revision = mutableIntStateOf(0)
    /**
     * Whether Home is drawing a shuffled photo right now, set by [PhotoShuffleWallpaper] while it is on screen. Liquid
     * Glass's edge runs outside Compose and has to know which picture Home shows, or it bends the saved one instead.
     */
    @Volatile var showing = false
    private const val PREFS = "photo_shuffle"
    private const val INDEX = "index"
    private const val CHANGED = "changedAt"
    private const val MAX_EDGE = 2048
    /** At most this many photos, like iOS's shuffle (which suggests about that many). */
    const val MAX_PHOTOS = 50

    private fun dir(context: Context) = File(context.filesDir, "shuffle").apply { mkdirs() }
    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun photos(context: Context): List<File> = dir(context).listFiles { f -> f.isFile && f.name.endsWith(".jpg") }.orEmpty().sortedBy { it.name }

    fun current(context: Context): File? {
        val all = photos(context)
        if (all.isEmpty()) return null
        return all[prefs(context).getInt(INDEX, 0).mod(all.size)]
    }

    /** The next photo: another one at random, never the same twice in a row. */
    fun next(context: Context) {
        val count = photos(context).size
        if (count < 2) return
        val now = prefs(context).getInt(INDEX, 0).mod(count)
        val pick = (now + 1 + (0 until count - 1).random()).mod(count)
        prefs(context).edit().putInt(INDEX, pick).putLong(CHANGED, System.currentTimeMillis()).apply()
        revision.intValue++
    }

    /** For Every Hour and Every Day: moves on once the time has come, checked when Home shows. */
    fun advanceIfDue(context: Context, every: String) {
        val changed = prefs(context).getLong(CHANGED, 0L)
        val now = System.currentTimeMillis()
        val due = when (every) {
            "HOUR" -> now - changed >= 60 * 60_000L
            "DAY" -> java.time.Instant.ofEpochMilli(changed).atZone(java.time.ZoneId.systemDefault()).toLocalDate() != LocalDate.now()
            else -> false
        }
        if (due) next(context)
    }

    /** Copies the picked photos in, each at most 2048 px on its long edge. Replaces the earlier set. */
    suspend fun replace(context: Context, uris: List<Uri>) = withContext(Dispatchers.IO) {
        val folder = dir(context)
        folder.listFiles().orEmpty().forEach { it.delete() }
        uris.take(MAX_PHOTOS).forEachIndexed { i, uri ->
            runCatching {
                val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
                    val edge = maxOf(info.size.width, info.size.height)
                    if (edge > MAX_EDGE) decoder.setTargetSize(info.size.width * MAX_EDGE / edge, info.size.height * MAX_EDGE / edge)
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
                File(folder, "%03d.jpg".format(i)).outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
                bitmap.recycle()
            }
        }
        prefs(context).edit().putInt(INDEX, 0).putLong(CHANGED, System.currentTimeMillis()).apply()
        revision.intValue++
    }

    fun decodeCurrent(context: Context): Bitmap? = current(context)?.let { runCatching { BitmapFactory.decodeFile(it.absolutePath) }.getOrNull() }
}

/** The photo Photo Shuffle shows now, read again when it changes; null with no photos. */
@Composable
private fun rememberShufflePhoto(): Bitmap? {
    val context = LocalContext.current.applicationContext
    val revision = PhotoShuffle.revision.intValue
    return produceState<Bitmap?>(null, revision) { value = withContext(Dispatchers.IO) { PhotoShuffle.decodeCurrent(context) } }.value
}

/** Fold Duo: Photo Shuffle's tone, from the photo on screen, so Home's text reads over it. */
@Composable
internal fun photoShuffleTone(): WallpaperTone {
    val photo = rememberShufflePhoto()
    return produceState(WallpaperTone(), photo) {
        value = withContext(Dispatchers.Default) {
            photo?.takeUnless { it.isRecycled }?.let { runCatching { android.app.WallpaperColors.fromBitmap(it).tone() }.getOrNull() } ?: WallpaperTone()
        }
    }.value
}

/**
 * Fold Duo: Home's background for Photo Shuffle: the current photo, filling the screen, fading into the next one when it
 * changes. With no photos picked yet, Fold Duo's own background shows instead.
 */
@Composable
internal fun PhotoShuffleWallpaper(every: String, modifier: Modifier = Modifier, scrim: HomeScrim = HomeScrim.None) {
    val context = LocalContext.current.applicationContext
    // While this is what Home shows, Liquid Glass's edge bends this photo and not the one saved as Fold Duo's background.
    DisposableEffect(Unit) { PhotoShuffle.showing = true; PhotoShuffle.revision.intValue++
        onDispose { PhotoShuffle.showing = false; PhotoShuffle.revision.intValue++ } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(every) {
        if (every == "UNLOCK") return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { PhotoShuffle.advanceIfDue(context, every); delay(60_000) } }
    }
    val photo = rememberShufflePhoto()
    if (photo == null) { DuneWallpaper(modifier, scrim); return }
    val reduceMotion = LocalReduceMotion.current
    Box(Modifier.fillMaxSize().then(modifier).homeScrim(scrim)) {
        Crossfade(photo, animationSpec = tween(if (reduceMotion) 0 else 700), label = "photo shuffle") { shown -> // english-only
            Image(shown.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
    }
}

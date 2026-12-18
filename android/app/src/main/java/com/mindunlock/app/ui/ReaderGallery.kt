package com.mindunlock.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mindunlock.app.data.local.*
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext

private sealed interface ImageState {
    data object Loading : ImageState
    data object Missing : ImageState
    data class Ready(val bitmap: Bitmap) : ImageState
}

@OptIn(ExperimentalCoroutinesApi::class)
@Composable
internal fun ReaderGallery(db: AppDatabase, item: ContentItemEntity) {
    val refs by produceState<List<String>>(emptyList(), item) {
        value = withContext(Dispatchers.Default) { ReaderMedia.references(item) }
    }
    val count = minOf(refs.size, ReaderMedia.MAX_IMAGES)
    if (count == 0) return
    var index by rememberSaveable(item.uid) { mutableIntStateOf(0) }
    val position = index.coerceIn(0, count - 1)
    val context = LocalContext.current.applicationContext
    val path = refs[position]
    key(path) {
        val images = remember(db, path) {
            db.mediaCacheDao().observePath(path).distinctUntilChanged().mapLatest { entry ->
                if (entry == null) ImageState.Missing else withContext(Dispatchers.IO) {
                    val file = ReaderMedia.verifiedFile(File(context.filesDir, "media"), entry)
                    if (file == null) ImageState.Missing else decodeSample(file)
                }
            }.catch { emit(ImageState.Missing) }
        }
        val state by images.collectAsStateWithLifecycle(initialValue = ImageState.Loading)
        when (val image = state) {
            ImageState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
            ImageState.Missing -> Text("تصویر محلی پیدا نشد یا بررسی فایل ناموفق بود.")
            is ImageState.Ready -> Image(image.bitmap.asImageBitmap(), "تصویر آموزشی",
                Modifier.fillMaxWidth().heightIn(max = 420.dp), contentScale = ContentScale.Fit)
        }
    }
    if (count > 1) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = { index = position - 1 }, enabled = position > 0) { Text("تصویر قبلی") }
        Text(PersianDate.toPersianDigits("${position + 1} از $count"))
        TextButton(onClick = { index = position + 1 }, enabled = position < count - 1) { Text("تصویر بعدی") }
    }
    if (refs.size > count) Text("برای محدود کردن مصرف حافظه، فقط ۵۰ تصویر نخست این مطلب نمایش داده می‌شود.")
}

private fun decodeSample(file: File): ImageState {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth !in 1..32768 || bounds.outHeight !in 1..32768) return ImageState.Missing
    var sample = 1
    while (bounds.outWidth > 1080 * sample || bounds.outHeight > 1440 * sample) sample *= 2
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.RGB_565
    }
    val bitmap = BitmapFactory.decodeFile(file.path, options) ?: return ImageState.Missing
    return ImageState.Ready(bitmap)
}

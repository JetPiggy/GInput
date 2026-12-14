package com.jetpiggy.ginput.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jetpiggy.ginput.R
import com.jetpiggy.ginput.clipboard.ClipImage
import com.jetpiggy.ginput.clipboard.ImageRef
import com.jetpiggy.ginput.clipboard.ImageSource
import com.jetpiggy.ginput.clipboard.ImageThumbnail
import com.jetpiggy.ginput.clipboard.SavedImageStore
import com.jetpiggy.ginput.clipboard.SavedImages
import kotlinx.coroutines.launch

/**
 * 常用圖片頁：用系統的相片挑選器加入（不要求儲存空間權限）、刪除（先確認）和調整次序。
 * 圖片只存在這部手機，不備份。規則見 docs/spec/v1.md 的「設定 App」。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SavedImagesScreen(store: SavedImageStore, onBack: () -> Unit) {
    val images by store.images.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var deleting by rememberSaveable { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(SavedImages.MAX_IMAGES)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val result = store.addUris(uris)
            val messages = buildList {
                if (result.rejected > 0) add(context.resources.getQuantityString(R.plurals.saved_images_rejected, result.rejected, result.rejected))
                if (result.full > 0) add(context.getString(R.string.saved_images_full, SavedImages.MAX_IMAGES))
            }
            if (messages.isNotEmpty()) Toast.makeText(context, messages.joinToString("\n"), Toast.LENGTH_LONG).show()
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.saved_images)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                },
            )
        },
        floatingActionButton = {
            if (!images.full) {
                ExtendedFloatingActionButton(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.phrase_add)) },
                )
            }
        },
    ) { padding ->
        // 底部留空位，「加入」按鈕不會遮住最後一項。
        LazyColumn(
            contentPadding = PaddingValues(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() + 88.dp),
        ) {
            item {
                val hint = when {
                    images.items.isEmpty() -> stringResource(R.string.saved_images_empty)
                    images.full -> stringResource(R.string.saved_images_full, SavedImages.MAX_IMAGES)
                    else -> stringResource(R.string.saved_images_hint, SavedImages.MAX_IMAGES)
                }
                Text(
                    text = hint + "\n\n" + stringResource(R.string.saved_images_no_backup),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
            itemsIndexed(images.items, key = { _, name -> name }) { index, name ->
                ImageRow(
                    image = ImageRef(ImageSource.Saved, name),
                    position = index + 1,
                    canMoveUp = index > 0,
                    canMoveDown = index < images.items.lastIndex,
                    onDelete = { deleting = name },
                    onMove = { offset -> store.update { it.move(name, offset) } },
                )
                HorizontalDivider()
            }
        }
    }

    deleting?.let { name ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.saved_image_delete_prompt)) },
            text = {
                ImageThumbnail(ImageRef(ImageSource.Saved, name).file(context), maxSize = 160.dp)
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        store.update { it.remove(name) }
                        deleting = null
                    },
                ) {
                    Text(stringResource(R.string.clipboard_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.action_cancel)) }
            },
        )
    }
}

@Composable
private fun ImageRow(
    image: ImageRef,
    position: Int,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onDelete: () -> Unit,
    onMove: (Int) -> Unit,
) {
    val context = LocalContext.current
    // TalkBack 讀出的名稱：「第 3 張圖片」或「第 3 張 GIF 圖片」。
    val name = stringResource(
        if (ClipImage.isGif(image.name)) R.string.saved_image_gif_name else R.string.saved_image_name,
        position,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 88.dp)
            .padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            ImageThumbnail(image.file(context), maxSize = 72.dp)
        }
        Text(
            text = name,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 4.dp),
        )
        IconButton(onClick = { onMove(-1) }, enabled = canMoveUp) {
            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = stringResource(R.string.phrase_move_up, name))
        }
        IconButton(onClick = { onMove(1) }, enabled = canMoveDown) {
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = stringResource(R.string.phrase_move_down, name))
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Filled.Delete, contentDescription = stringResource(R.string.clipboard_delete))
        }
    }
}

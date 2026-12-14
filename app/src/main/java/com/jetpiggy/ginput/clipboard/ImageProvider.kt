package com.jetpiggy.ginput.clipboard

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * 把剪貼簿歷史和常用圖片的一張圖片交給文字框所在的 App（Commit Content API）。不公開（exported 為 false），
 * 其他 App 只能讀輸入法按一下時暫時授權的那一張；只可以讀，網址是 content://<套件名稱>.images/<來源>/<檔名>。
 * 檔名只接受 ClipImage.nameFor 的格式，讀不到資料夾以外的檔案。
 */
class ImageProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("只可以讀")
        val file = fileOf(uri)?.takeIf { it.exists() } ?: throw FileNotFoundException()
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String? = uri.lastPathSegment?.let(ImageType::fromName)?.mimeType

    /** 有些 App 收圖時會問檔名和大小。 */
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? {
        val file = fileOf(uri)?.takeIf { it.exists() } ?: return null
        val type = ImageType.fromName(file.name) ?: return null
        val columns = projection?.filter { it == OpenableColumns.DISPLAY_NAME || it == OpenableColumns.SIZE }?.toTypedArray()
            ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns, 1).apply {
            addRow(columns.map { if (it == OpenableColumns.DISPLAY_NAME) "image.${type.extension}" else file.length() })
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()

    private fun fileOf(uri: Uri): File? {
        val context = context ?: return null
        val segments = uri.pathSegments
        if (uri.authority != authority(context) || segments.size != 2) return null
        val source = ImageSource.fromSegment(segments[0]) ?: return null
        val name = segments[1].takeIf(ClipImage::isValidName) ?: return null
        return ImageRef(source, name).file(context)
    }

    companion object {
        private fun authority(context: Context) = "${context.packageName}.images"

        fun uri(context: Context, image: ImageRef): Uri = Uri.Builder()
            .scheme("content")
            .authority(authority(context))
            .appendPath(image.source.segment)
            .appendPath(image.name)
            .build()
    }
}

package com.kousei.kaorios.payload

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.core.content.FileProvider
import com.kousei.kaorios.R
import java.io.File

object PayloadDumpIntents {

    fun fileProviderAuthority(context: Context): String =
        "${context.packageName}.payloaddump.fileprovider"

    /**
     * Mở thư mục chứa file .img (Documents UI trên bộ nhớ primary).
     * Nếu không được, thử mở chính file qua FileProvider.
     */
    fun openContainingFolder(context: Context, imageFile: File): Boolean {
        val parent = imageFile.parentFile ?: return false
        if (!parent.exists()) return false
        val app = context.applicationContext
        try {
            val storageRoot = Environment.getExternalStorageDirectory().absolutePath
            val parentPath = parent.absolutePath
            if (parentPath.startsWith(storageRoot)) {
                val relative = parentPath.removePrefix(storageRoot).trimStart('/')
                val documentId = "primary:$relative"
                val uri = DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents",
                    documentId
                )
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, DocumentsContract.Document.MIME_TYPE_DIR)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                app.startActivity(intent)
                return true
            }
        } catch (_: Exception) {
        }
        return tryOpenImageWithFileProvider(app, imageFile)
    }

    private fun tryOpenImageWithFileProvider(context: Context, imageFile: File): Boolean {
        if (!imageFile.exists()) return false
        return try {
            val uri = FileProvider.getUriForFile(
                context,
                fileProviderAuthority(context),
                imageFile
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/octet-stream")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun shareDumpedFile(context: Context, imageFile: File): Boolean {
        if (!imageFile.exists() || !imageFile.isFile) return false
        val app = context.applicationContext
        return try {
            val uri = FileProvider.getUriForFile(
                app,
                fileProviderAuthority(app),
                imageFile
            )
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                clipData = ClipData.newRawUri("", uri)
            }
            app.startActivity(
                Intent.createChooser(share, app.getString(R.string.payload_share_dump_title))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    fun showOpenFailedToast(context: Context) {
        Toast.makeText(
            context.applicationContext,
            context.applicationContext.getString(R.string.payload_open_folder_failed),
            Toast.LENGTH_SHORT
        ).show()
    }
}

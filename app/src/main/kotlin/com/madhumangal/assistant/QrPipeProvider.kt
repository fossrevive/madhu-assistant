/*
 * Copyright 2026 Madhu Project Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */

package com.madhumangal.assistant

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import dev.madhu.contract.ScreenQrContract
import java.io.ByteArrayOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedDeque

/**
 * In-RAM ContentProvider.openPipeHelper streaming PNG screenshots to madhu-qr
 * without hitting Android's 1 MB Binder cap or touching disk storage.
 */
class QrPipeProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = ScreenQrContract.MIME_TYPE_PNG

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val token = uri.lastPathSegment ?: return null
        val pngBytes = pendingFrames.remove(token) ?: return null
        return openPipeHelper(
            uri,
            ScreenQrContract.MIME_TYPE_PNG,
            null,
            pngBytes,
            PipeDataWriter { output, _, _, _, bytes ->
                runCatching {
                    ParcelFileDescriptor.AutoCloseOutputStream(output).use { stream ->
                        stream.write(bytes)
                        stream.flush()
                    }
                }
            },
        )
    }

    override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        private const val MAX_PENDING_FRAMES = 8
        private val pendingFrames = ConcurrentHashMap<String, ByteArray>()
        private val pendingOrder = ConcurrentLinkedDeque<String>()

        fun encodeBitmapToPngBytes(bitmap: Bitmap): ByteArray? = runCatching {
            val isHardware = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                bitmap.config == Bitmap.Config.HARDWARE
            val software = if (isHardware) bitmap.copy(Bitmap.Config.ARGB_8888, false) else bitmap
            if (software == null) return@runCatching null
            try {
                val baos = ByteArrayOutputStream()
                if (software.compress(Bitmap.CompressFormat.PNG, 100, baos)) baos.toByteArray() else null
            } finally {
                if (software !== bitmap) software.recycle()
            }
        }.getOrNull()

        fun stageBitmapAsPipeUri(applicationId: String, bitmap: Bitmap): Uri {
            val bytes = encodeBitmapToPngBytes(bitmap) ?: ByteArray(0)
            return stagePngBytesAsPipeUri(applicationId, bytes)
        }

        fun stagePngBytesAsPipeUri(applicationId: String, pngBytes: ByteArray): Uri {
            val token = UUID.randomUUID().toString()
            pendingFrames[token] = pngBytes
            pendingOrder.addLast(token)
            while (pendingOrder.size > MAX_PENDING_FRAMES) {
                val oldest = pendingOrder.pollFirst() ?: break
                pendingFrames.remove(oldest)
            }
            return Uri.parse(ScreenQrContract.buildPipeUri(applicationId, token))
        }
    }
}

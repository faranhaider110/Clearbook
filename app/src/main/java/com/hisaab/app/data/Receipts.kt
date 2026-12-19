package com.hisaab.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Receipt photos. Stored only inside the app, encrypted with a hardware-backed key,
 * so they never appear in the gallery and no other app can read them.
 */
object Receipts {
    private const val ALIAS = "clearbook_receipts"
    private const val MAX_SIDE = 1800

    private fun dir(ctx: Context) = File(ctx.filesDir, "receipts").apply { mkdirs() }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256).build())
        return gen.generateKey()
    }

    /** Saves already-compressed JPEG bytes; returns the stored file name. */
    fun saveJpeg(ctx: Context, jpeg: ByteArray): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val name = java.util.UUID.randomUUID().toString() + ".enc"
        val out = c.doFinal(jpeg)
        File(dir(ctx), name).outputStream().use { it.write(byteArrayOf(c.iv.size.toByte())); it.write(c.iv); it.write(out) }
        return name
    }

    /** Reads a picked or captured image, shrinks it to a sensible size, and stores it encrypted. */
    fun saveFromUri(ctx: Context, uri: Uri): String? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_SIDE * 2) sample *= 2
        val bmp = ctx.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw IllegalStateException("unreadable image")
        val rotated = rotateFromExif(ctx, uri, bmp)
        val scale = MAX_SIDE.toFloat() / maxOf(rotated.width, rotated.height)
        val sized = if (scale < 1f) Bitmap.createScaledBitmap(rotated, (rotated.width * scale).toInt(), (rotated.height * scale).toInt(), true) else rotated
        val buf = ByteArrayOutputStream()
        sized.compress(Bitmap.CompressFormat.JPEG, 82, buf)
        saveJpeg(ctx, buf.toByteArray())
    } catch (e: Exception) { null }

    private fun rotateFromExif(ctx: Context, uri: Uri, bmp: Bitmap): Bitmap = try {
        val deg = ctx.contentResolver.openInputStream(uri)?.use {
            when (android.media.ExifInterface(it).getAttributeInt(
                android.media.ExifInterface.TAG_ORIENTATION, 1)) { 6 -> 90f; 3 -> 180f; 8 -> 270f; else -> 0f }
        } ?: 0f
        if (deg == 0f) bmp else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, android.graphics.Matrix().apply { postRotate(deg) }, true)
    } catch (e: Exception) { bmp }

    /** Decrypted JPEG bytes (for showing and for backups). */
    fun jpeg(ctx: Context, name: String): ByteArray? = try {
        val all = File(dir(ctx), name).readBytes()
        val ivLen = all[0].toInt()
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, all.copyOfRange(1, 1 + ivLen)))
        c.doFinal(all.copyOfRange(1 + ivLen, all.size))
    } catch (e: Exception) { null }

    fun bitmap(ctx: Context, name: String, maxSide: Int = 0): Bitmap? = jpeg(ctx, name)?.let { b ->
        if (maxSide <= 0) BitmapFactory.decodeByteArray(b, 0, b.size)
        else {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(b, 0, b.size, o)
            var s = 1; while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= maxSide) s *= 2
            BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = s })
        }
    }

    fun delete(ctx: Context, name: String) { File(dir(ctx), name).delete() }

    /** A temporary file the camera app can write into (it's encrypted and removed right after). */
    fun cameraTarget(ctx: Context): Pair<File, Uri> {
        val f = File(File(ctx.cacheDir, "camera").apply { mkdirs() }, "shot.jpg")
        return f to androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".receipts", f)
    }

    /** Removes photos whose transaction no longer exists. */
    suspend fun cleanOrphans(ctx: Context) {
        val dao = AppDb.get(ctx).dao()
        val ids = dao.allTxnIds().toSet()
        dao.allAttachments().filter { it.txnId !in ids }.forEach { delete(ctx, it.fileName); dao.deleteAttachment(it.id) }
    }
}

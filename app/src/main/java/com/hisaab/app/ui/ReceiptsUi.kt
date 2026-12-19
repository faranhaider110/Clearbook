package com.hisaab.app.ui

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.hisaab.app.data.Attachment
import com.hisaab.app.data.HisaabDao
import com.hisaab.app.data.Receipts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Receipt photos on a transaction. For a saved transaction they're attached straight away;
 * for a new one they wait in [pending] until it's saved.
 */
@Composable
fun ReceiptsSection(txnId: Long?, dao: HisaabDao, pending: List<String>, onPending: (List<String>) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved by remember(txnId) { if (txnId != null) dao.attachmentsFor(txnId) else flowOf(emptyList()) }.collectAsState(emptyList())
    var viewing by remember { mutableStateOf<Pair<String, Attachment?>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun add(uri: android.net.Uri) {
        busy = true; problem = null
        scope.launch {
            val name = withContext(Dispatchers.IO) { Receipts.saveFromUri(ctx.applicationContext, uri) }
            if (name == null) problem = "Couldn't read that image"
            else if (txnId != null) dao.insertAttachment(Attachment(txnId = txnId, fileName = name, addedAt = System.currentTimeMillis()))
            else onPending(pending + name)
            busy = false
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(::add) }
    var shot by remember { mutableStateOf<Pair<java.io.File, android.net.Uri>?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val s = shot
        if (ok && s != null) { add(s.second) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Receipts", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        val all = saved.map { it.fileName to it } + pending.map { it to null }
        if (all.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            all.forEach { (name, att) -> Thumb(name) { viewing = name to att } }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(enabled = !busy, onClick = {
                try {
                    val t = Receipts.cameraTarget(ctx); shot = t; camera.launch(t.second)
                } catch (e: Exception) { problem = "No camera app found" }
            }, modifier = Modifier.weight(1f)) { FitText("📷  Take photo") }
            OutlinedButton(enabled = !busy, onClick = {
                gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }, modifier = Modifier.weight(1f)) { FitText("🖼️  From gallery") }
        }
        Text(if (busy) "Saving…" else problem ?: "Kept private and encrypted inside Money Trail. Not added to your gallery.",
            style = MaterialTheme.typography.bodySmall,
            color = if (problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
    }

    viewing?.let { (name, att) ->
        ReceiptViewer(name, onClose = { viewing = null }, onDelete = {
            scope.launch {
                if (att != null) dao.deleteAttachment(att.id) else onPending(pending - name)
                withContext(Dispatchers.IO) { Receipts.delete(ctx.applicationContext, name) }
                viewing = null
            }
        })
    }
}

@Composable
private fun Thumb(name: String, onClick: () -> Unit) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, name) { value = withContext(Dispatchers.IO) { Receipts.bitmap(ctx.applicationContext, name, 240) } }
    Box(Modifier.size(76.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        bmp?.let { Image(it.asImageBitmap(), "Receipt", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } ?: Text("🧾")
    }
}

@Composable
private fun ReceiptViewer(name: String, onClose: () -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val bmp by produceState<Bitmap?>(null, name) { value = withContext(Dispatchers.IO) { Receipts.bitmap(ctx.applicationContext, name, 2000) } }
    var confirm by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.94f)).padding(16.dp)) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                bmp?.let { Image(it.asImageBitmap(), "Receipt", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                    ?: Text("Loading…", color = Color.White)
            }
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { confirm = true }, modifier = Modifier.weight(1f).height(48.dp)) {
                    Text("Remove", color = MaterialTheme.colorScheme.error)
                }
                FilledTonalButton(onClick = onClose, modifier = Modifier.weight(1f).height(48.dp)) { Text("Close") }
            }
        }
    }
    if (confirm) AppDialog(onDismiss = { confirm = false }, icon = "🗑️", destructive = true,
        title = "Remove this receipt?", message = "The photo is deleted from Money Trail. The transaction stays.",
        confirmText = "Remove", onConfirm = { confirm = false; onDelete() })
}

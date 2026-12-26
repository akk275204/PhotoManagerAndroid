package com.example.photomanager

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.rememberAsyncImagePainter
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class Folder(val id: String, val parentId: String?, var name: String, var note: String = "")
data class Photo(val id: String, val folderId: String, var name: String, val fileName: String, var note: String = "")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PhotoManagerApp() }
    }
}

class Store(private val context: Context) {
    val folders = mutableStateListOf<Folder>()
    val photos = mutableStateListOf<Photo>()
    private val prefs = context.getSharedPreferences("photo_manager", Context.MODE_PRIVATE)
    val imageDir = File(context.filesDir, "photos").apply { mkdirs() }

    init { load() }

    private fun load() {
        try {
            val data = prefs.getString("data", "{}") ?: "{}"
            val obj = JSONObject(data)
            val fa = obj.optJSONArray("folders") ?: JSONArray()
            val pa = obj.optJSONArray("photos") ?: JSONArray()
            for (i in 0 until fa.length()) {
                val x = fa.getJSONObject(i)
                folders.add(Folder(x.getString("id"), x.optString("parent").takeIf { it != "null" && it.isNotEmpty() }, x.getString("name"), x.optString("note")))
            }
            for (i in 0 until pa.length()) {
                val x = pa.getJSONObject(i)
                val p = Photo(x.getString("id"), x.getString("folder"), x.getString("name"), x.getString("file"), x.optString("note"))
                if (File(imageDir, p.fileName).exists()) photos.add(p)
            }
        } catch (_: Exception) { }
    }

    fun save() {
        val obj = JSONObject()
        val fa = JSONArray()
        folders.forEach { f -> fa.put(JSONObject().put("id", f.id).put("parent", f.parentId).put("name", f.name).put("note", f.note)) }
        val pa = JSONArray()
        photos.forEach { p -> pa.put(JSONObject().put("id", p.id).put("folder", p.folderId).put("name", p.name).put("file", p.fileName).put("note", p.note)) }
        obj.put("folders", fa).put("photos", pa)
        prefs.edit().putString("data", obj.toString()).apply()
    }

    fun backupTo(uri: Uri) {
        val data = prefs.getString("data", "{}") ?: "{}"
        context.contentResolver.openOutputStream(uri)?.use { raw ->
            ZipOutputStream(raw).use { zip ->
                zip.putNextEntry(ZipEntry("manager-data.json"))
                zip.write(data.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                imageDir.listFiles()?.forEach { file ->
                    if (file.isFile) {
                        zip.putNextEntry(ZipEntry("photos/${file.name}"))
                        file.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                    }
                }
            }
        }
    }

    fun restoreFrom(uri: Uri) {
        val temp = File(context.cacheDir, "photo-manager-restore").apply {
            deleteRecursively()
            mkdirs()
        }
        var jsonText: String? = null
        context.contentResolver.openInputStream(uri)?.use { input ->
            ZipInputStream(input).use { zip ->
                var entry = zip.nextEntry
                while (entry != null) {
                    val safeName = entry.name.replace("\\\\", "/")
                    if (!entry.isDirectory && !safeName.startsWith("/") && !safeName.contains("../")) {
                        if (safeName == "manager-data.json") {
                            jsonText = zip.readBytes().toString(Charsets.UTF_8)
                        } else if (safeName.startsWith("photos/")) {
                            val out = File(temp, safeName.substringAfter("photos/"))
                            out.parentFile?.mkdirs()
                            out.outputStream().use { zip.copyTo(it) }
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        }
        if (jsonText != null) {
            val parsed = JSONObject(jsonText!!)
            val fa = parsed.optJSONArray("folders") ?: JSONArray()
            val pa = parsed.optJSONArray("photos") ?: JSONArray()
            folders.clear()
            photos.clear()
            imageDir.listFiles()?.forEach { it.delete() }
            temp.listFiles()?.forEach { it.copyTo(File(imageDir, it.name), overwrite = true) }
            for (i in 0 until fa.length()) {
                val x = fa.getJSONObject(i)
                folders.add(Folder(x.getString("id"), x.optString("parent").takeIf { it != "null" && it.isNotEmpty() }, x.getString("name"), x.optString("note")))
            }
            for (i in 0 until pa.length()) {
                val x = pa.getJSONObject(i)
                val p = Photo(x.getString("id"), x.getString("folder"), x.getString("name"), x.getString("file"), x.optString("note"))
                if (File(imageDir, p.fileName).exists()) photos.add(p)
            }
            save()
        }
        temp.deleteRecursively()
    }

    fun addFolder(parent: String?, name: String) {
        folders.add(Folder(UUID.randomUUID().toString(), parent, name.trim()))
        save()
    }

    fun importPhoto(uri: Uri, folderId: String) {
        try {
            val id = UUID.randomUUID().toString()
            val fileName = "$id.jpg"
            val target = File(imageDir, fileName)
            context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { output -> input.copyTo(output) } }
            if (target.exists() && target.length() > 0) {
                photos.add(Photo(id, folderId, "Photo ${photos.size + 1}", fileName))
                save()
            } else target.delete()
        } catch (_: Exception) { }
    }

    fun deletePhoto(p: Photo) {
        photos.remove(p); File(imageDir, p.fileName).delete(); save()
    }
    fun moveFolder(folderId: String, newParentId: String?) {
        if (newParentId == folderId) return
        fun isInside(candidate: String?, ancestor: String): Boolean {
            var cursor = candidate
            while (cursor != null) {
                if (cursor == ancestor) return true
                cursor = folders.firstOrNull { it.id == cursor }?.parentId
            }
            return false
        }
        if (newParentId != null && isInside(newParentId, folderId)) return
        folders.firstOrNull { it.id == folderId }?.parentId = newParentId
        save()
    }

    fun deleteFolder(folder: Folder) {
        val descendants = folders.filter { it.parentId == folder.id }.toList()
        descendants.forEach { deleteFolder(it) }
        photos.filter { it.folderId == folder.id }.toList().forEach { deletePhoto(it) }
        folders.remove(folder); save()
    }
    fun folderPath(id: String): String {
        val f = folders.firstOrNull { it.id == id } ?: return "Folder"
        return (if (f.parentId == null) "" else folderPath(f.parentId) + " / ") + f.name
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhotoManagerApp() {
    val context = LocalContext.current
    val store = remember { Store(context) }
    var currentFolder by remember { mutableStateOf<String?>(null) }
    var search by remember { mutableStateOf("") }
    var dialog by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var noteTarget by remember { mutableStateOf("") }
    var selectedPhoto by remember { mutableStateOf<Photo?>(null) }
    var actionPhoto by remember { mutableStateOf<Photo?>(null) }
    var destination by remember { mutableStateOf("") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { store.importPhoto(it, currentFolder ?: "root") }
    }
    val backupPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) runCatching { store.backupTo(uri) }
    }
    val restorePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) runCatching { store.restoreFrom(uri) }
    }

    val current = store.folders.firstOrNull { it.id == currentFolder }
    val visibleFolders = store.folders.filter { it.parentId == currentFolder }
        .filter { search.isBlank() || it.name.contains(search, true) || it.note.contains(search, true) }
    val visiblePhotos = store.photos.filter { it.folderId == (currentFolder ?: "root") }
        .filter { search.isBlank() || it.name.contains(search, true) || it.note.contains(search, true) }

    MaterialTheme(colorScheme = lightColorScheme(primary = androidx.compose.ui.graphics.Color(0xFF4658A8), background = androidx.compose.ui.graphics.Color(0xFFF6F7FB))) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Column {
                        Text("Photo Manager", fontWeight = FontWeight.Bold)
                        Text(if (current == null) "My Library" else store.folderPath(current.id), style = MaterialTheme.typography.labelSmall)
                    } },
                    navigationIcon = {
                        if (currentFolder != null) IconButton(onClick = { currentFolder = current?.parentId }) { Icon(Icons.Default.ArrowBack, "Back") }
                    },
                    actions = {
                        IconButton(onClick = { dialog = "folder"; text = "" }) { Icon(Icons.Default.CreateNewFolder, "New folder") }
                        IconButton(onClick = { picker.launch(arrayOf("image/*")) }) { Icon(Icons.Default.AddPhotoAlternate, "Add photos") }
                    }
                )
            },
            floatingActionButton = {
                FloatingActionButton(onClick = { dialog = "folder"; text = "" }) { Icon(Icons.Default.CreateNewFolder, "Create folder") }
            }
        ) { padding ->
            Column(Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp)) {
                OutlinedTextField(
                    value = search, onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search folders, photos and notes") },
                    leadingIcon = { Icon(Icons.Default.Search, null) },
                    singleLine = true
                )
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Folders (${visibleFolders.size})", fontWeight = FontWeight.Bold)
                    TextButton(onClick = { dialog = "folder"; text = "" }) { Text("+ New folder") }
                }
                if (visibleFolders.isEmpty() && visiblePhotos.isEmpty()) {
                    Text("यहाँ अभी कुछ नहीं है। + से फोल्डर बनाएँ या फोटो जोड़ें।", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 18.dp))
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    visibleFolders.forEach { folder ->
                        Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                            Row(Modifier.fillMaxWidth().combinedClickable(
                                onClick = { currentFolder = folder.id },
                                onLongClick = { noteTarget = folder.id; text = folder.name; dialog = "rename" }
                            ).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Folder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(folder.name, fontWeight = FontWeight.SemiBold)
                                    Text("${store.folders.count { it.parentId == folder.id }} folders • ${store.photos.count { it.folderId == folder.id }} photos", style = MaterialTheme.typography.labelSmall)
                                    if (folder.note.isNotBlank()) Text(folder.note, maxLines = 1, style = MaterialTheme.typography.bodySmall)
                                }
                                IconButton(onClick = { noteTarget = folder.id; text = folder.note; dialog = "folderNote" }) { Icon(Icons.Default.EditNote, "Folder note") }
                                IconButton(onClick = { noteTarget = folder.id; text = folder.name; dialog = "rename" }) { Icon(Icons.Default.MoreVert, "Folder options") }
                            }
                        }
                    }
                }
                if (visiblePhotos.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text("Photos (${visiblePhotos.size})", fontWeight = FontWeight.Bold)
                    LazyVerticalGrid(columns = GridCells.Fixed(3), modifier = Modifier.heightIn(max = 520.dp), contentPadding = PaddingValues(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(visiblePhotos, key = { it.id }) { photo ->
                            Card {
                                Column {
                                    Image(
                                        painter = rememberAsyncImagePainter(File(store.imageDir, photo.fileName)),
                                        contentDescription = photo.name,
                                        modifier = Modifier.fillMaxWidth().height(105.dp).clickable { selectedPhoto = photo },
                                        contentScale = ContentScale.Crop
                                    )
                                    Text(photo.name, modifier = Modifier.padding(start = 6.dp, top = 4.dp), maxLines = 1, style = MaterialTheme.typography.labelMedium)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = { selectedPhoto = photo }) { Icon(Icons.Default.Notes, "Photo note") }
                                        IconButton(onClick = { actionPhoto = photo; dialog = "photoActions" }) { Icon(Icons.Default.MoreVert, "Photo actions") }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { backupPicker.launch("PhotoManager-Backup.zip") }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Backup, null); Spacer(Modifier.width(4.dp)); Text("Backup")
                    }
                    OutlinedButton(onClick = { restorePicker.launch(arrayOf("application/zip", "application/octet-stream")) }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Restore, null); Spacer(Modifier.width(4.dp)); Text("Restore")
                    }
                }
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { dialog = "folder"; text = "" }, modifier = Modifier.weight(1f)) { Icon(Icons.Default.CreateNewFolder, null); Spacer(Modifier.width(4.dp)); Text("Folder") }
                    Button(onClick = { picker.launch(arrayOf("image/*")) }, modifier = Modifier.weight(1f)) { Icon(Icons.Default.AddPhotoAlternate, null); Spacer(Modifier.width(4.dp)); Text("Add Photos") }
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (dialog == "folder") SimpleTextDialog("नया फोल्डर", "फोल्डर का नाम", text, { text = it }, { if (text.isNotBlank()) store.addFolder(currentFolder, text); dialog = "" }) { dialog = "" }
    if (dialog == "folderNote") SimpleTextDialog("फोल्डर नोट", "इस फोल्डर के बारे में लिखें", text, { text = it }, {
        store.folders.firstOrNull { it.id == noteTarget }?.note = text; store.save(); dialog = ""
    }, multiline = true) { dialog = "" }
    if (dialog == "rename") AlertDialog(
        onDismissRequest = { dialog = "" },
        title = { Text("फोल्डर विकल्प") },
        text = { Column {
            OutlinedTextField(value = text, onValueChange = { text = it }, label = { Text("नया नाम") })
            TextButton(onClick = { dialog = "folderMove" }) { Text("Move folder") }
            TextButton(onClick = { store.folders.firstOrNull { it.id == noteTarget }?.let { store.deleteFolder(it) }; dialog = "" }) { Text("Delete folder and contents", color = MaterialTheme.colorScheme.error) }
        } },
        confirmButton = { TextButton(onClick = { store.folders.firstOrNull { it.id == noteTarget }?.name = text; store.save(); dialog = "" }) { Text("Save") } },
        dismissButton = { TextButton(onClick = { dialog = "" }) { Text("Cancel") } }
    )
    if (dialog == "folderMove") AlertDialog(
        onDismissRequest = { dialog = "" },
        title = { Text("Move folder to") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            TextButton(onClick = { store.moveFolder(noteTarget, null); dialog = "" }) { Text("Main screen") }
            store.folders.filter { it.id != noteTarget }.forEach { target ->
                TextButton(onClick = { store.moveFolder(noteTarget, target.id); dialog = "" }) { Text(store.folderPath(target.id)) }
            }
        } },
        confirmButton = { TextButton(onClick = { dialog = "" }) { Text("Cancel") } }
    )
    if (dialog == "photoActions") AlertDialog(
        onDismissRequest = { dialog = "" }, title = { Text("Photo options") },
        text = { Text("इस फोटो के लिए क्या करना है?") },
        confirmButton = { TextButton(onClick = { selectedPhoto = actionPhoto; dialog = "" }) { Text("Note / View") } },
        dismissButton = { Row {
            TextButton(onClick = { actionPhoto?.let { store.deletePhoto(it) }; dialog = "" }) { Text("Delete") }
            TextButton(onClick = { dialog = "moveCopy" }) { Text("Move / Copy") }
        } }
    )
    if (dialog == "moveCopy") {
        AlertDialog(
            onDismissRequest = { dialog = "" }, title = { Text("Move / Copy photo") },
            text = { Column {
                Text("Destination folder चुनें:")
                store.folders.filter { it.id != actionPhoto?.folderId }.forEach { f ->
                    TextButton(onClick = { destination = f.id; dialog = "moveCopyConfirm" }) { Text(store.folderPath(f.id)) }
                }
                if (store.folders.none { it.id != actionPhoto?.folderId }) Text("पहले दूसरा फोल्डर बनाएँ।")
            } },
            confirmButton = { TextButton(onClick = { dialog = "" }) { Text("Close") } }
        )
    }
    if (dialog == "moveCopyConfirm") AlertDialog(
        onDismissRequest = { dialog = "" }, title = { Text("क्या करना है?") },
        confirmButton = {
            Row {
                TextButton(onClick = {
                    actionPhoto?.let { p -> store.photos.firstOrNull { it.id == p.id }?.folderId = destination; store.save() }
                    dialog = ""
                }) { Text("Move") }
                TextButton(onClick = {
                    actionPhoto?.let { p ->
                        val newId = UUID.randomUUID().toString()
                        val old = File(store.imageDir, p.fileName)
                        val newName = "$newId.jpg"
                        old.copyTo(File(store.imageDir, newName), overwrite = true)
                        store.photos.add(Photo(newId, destination, p.name + " copy", newName, p.note))
                        store.save()
                    }
                    dialog = ""
                }) { Text("Copy") }
            }
        },
        dismissButton = { TextButton(onClick = { dialog = "" }) { Text("Cancel") } }
    )
    selectedPhoto?.let { photo ->
        var note by remember(photo.id) { mutableStateOf(photo.note) }
        AlertDialog(
            onDismissRequest = { selectedPhoto = null },
            title = { Text(photo.name) },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                Image(painter = rememberAsyncImagePainter(File(store.imageDir, photo.fileName)), contentDescription = null, modifier = Modifier.fillMaxWidth().height(220.dp), contentScale = ContentScale.Fit)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("इस फोटो के बारे में नोट") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
            } },
            confirmButton = { TextButton(onClick = { photo.note = note; store.save(); selectedPhoto = null }) { Text("Save note") } },
            dismissButton = { TextButton(onClick = { selectedPhoto = null }) { Text("Close") } }
        )
    }
}

@Composable
fun SimpleTextDialog(
    title: String, label: String, value: String, onValue: (String) -> Unit,
    onSave: () -> Unit, multiline: Boolean = false, onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = { OutlinedTextField(value = value, onValueChange = onValue, label = { Text(label) }, modifier = Modifier.fillMaxWidth(), minLines = if (multiline) 4 else 1) },
        confirmButton = { TextButton(onClick = onSave) { Text("Save") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Cancel") } }
    )
}

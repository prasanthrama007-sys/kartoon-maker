package com.kartoonmaker.app.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kartoonmaker.app.data.ProjectSummary
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ProjectListScreen(vm: EditorVM) {
    var creating by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<ProjectSummary?>(null) }
    var deleting by remember { mutableStateOf<ProjectSummary?>(null) }
    var showUpdates by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(Bg).padding(horizontal = 28.dp, vertical = 18.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Kartoon Maker", fontSize = 28.sp, fontWeight = FontWeight.Black, color = Color.White)
                Text("Pose characters, add voices, make cartoons", color = TextDim, fontSize = 14.sp)
            }
            Column(horizontalAlignment = Alignment.End, modifier = Modifier.padding(end = 12.dp)) {
                TextButton(onClick = { showUpdates = true; vm.checkUpdates() }) { Text("Updates & what's new") }
                Text("Version ${com.kartoonmaker.app.BuildConfig.VERSION_NAME}", color = TextDim, fontSize = 11.sp)
            }
            Button(onClick = { creating = true }) {
                Icon(Icons.Default.Add, null); Spacer(Modifier.width(6.dp)); Text("New cartoon")
            }
        }
        (vm.updateState as? UpdateState.Available)?.let { u ->
            Row(Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Accent)
                .combinedClickable(onClick = { showUpdates = true }).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text("🎉 New version 1.0.${u.latest.build} is ready", color = Color.White, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Text("See what's new →", color = Color.White)
            }
        }
        Spacer(Modifier.size(16.dp))
        if (vm.projects.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("No cartoons yet", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text("Tap “New cartoon” to start with two characters in a park.", color = TextDim)
                }
            }
        } else {
            LazyVerticalGrid(columns = GridCells.Adaptive(220.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(vm.projects, key = { it.id }) { s ->
                    var menu by remember { mutableStateOf(false) }
                    val thumb = remember(s.thumb?.lastModified()) { s.thumb?.let { BitmapFactory.decodeFile(it.absolutePath)?.asImageBitmap() } }
                    Box {
                        Column(Modifier.clip(RoundedCornerShape(14.dp)).background(Panel)
                            .combinedClickable(onClick = { vm.open(s.id) }, onLongClick = { menu = true })) {
                            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(PanelHi), contentAlignment = Alignment.Center) {
                                if (thumb != null) Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                else Text("🎬", fontSize = 36.sp)
                            }
                            Column(Modifier.padding(10.dp)) {
                                Text(s.name, color = Color.White, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(s.updatedAt)),
                                    color = TextDim, fontSize = 12.sp)
                            }
                        }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Open") }, onClick = { menu = false; vm.open(s.id) })
                            DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; renaming = s })
                            DropdownMenuItem(text = { Text("Duplicate") }, onClick = { menu = false; vm.duplicateProject(s.id) })
                            DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; deleting = s })
                        }
                    }
                }
            }
        }
    }

    if (showUpdates) UpdateDialog(vm) { showUpdates = false }
    if (creating) NameDialog("New cartoon", "My cartoon", onDismiss = { creating = false }) { creating = false; vm.newProject(it) }
    renaming?.let { s -> NameDialog("Rename", s.name, onDismiss = { renaming = null }) { renaming = null; vm.renameProject(s.id, it) } }
    deleting?.let { s ->
        AlertDialog(onDismissRequest = { deleting = null },
            title = { Text("Delete “${s.name}”?") },
            text = { Text("The project, its voices and images will be removed from this phone. This can't be undone.") },
            confirmButton = { TextButton(onClick = { vm.deleteProject(s.id); deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } })
    }
}

@Composable
fun NameDialog(title: String, initial: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(title) },
        text = { OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true) },
        confirmButton = { TextButton(onClick = { onOk(text.trim()) }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
fun UpdateDialog(vm: EditorVM, onDismiss: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val st = vm.updateState
    PanelDialog("Updates & what's new", onDismiss, widthDp = 620) {
        Text("You have version ${com.kartoonmaker.app.BuildConfig.VERSION_NAME}", color = TextDim)
        Spacer(Modifier.size(10.dp))
        when (st) {
            is UpdateState.Idle, is UpdateState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.CircularProgressIndicator(Modifier.size(22.dp)); Spacer(Modifier.width(10.dp))
                Text("Checking GitHub for a newer version…", color = Color.White)
            }
            is UpdateState.UpToDate -> Text("✅ You're on the newest version.", color = Color.White, fontWeight = FontWeight.Bold)
            is UpdateState.Available -> {
                Text("Version 1.0.${st.latest.build} is available (%.1f MB)".format(st.latest.apkSize / 1e6),
                    color = Color.White, fontWeight = FontWeight.Bold)
                Spacer(Modifier.size(8.dp))
                Button(onClick = { vm.downloadUpdate() }) { Text("Download & install") }
            }
            is UpdateState.Downloading -> {
                Text("Downloading… ${(st.progress * 100).toInt()}%", color = Color.White)
                Spacer(Modifier.size(8.dp))
                androidx.compose.material3.LinearProgressIndicator(progress = { st.progress }, modifier = Modifier.fillMaxWidth())
            }
            is UpdateState.Ready -> {
                Text("Download finished. Android will ask you to confirm the update; your cartoons are kept.", color = Color.White)
                Spacer(Modifier.size(8.dp))
                if (com.kartoonmaker.app.data.Updater.canInstall(ctx)) {
                    Button(onClick = { com.kartoonmaker.app.data.Updater.install(ctx, st.apk) }) { Text("Install update") }
                } else {
                    Text("First allow Kartoon Maker to install updates, then come back and tap Install.", color = TextDim, fontSize = 13.sp)
                    Row {
                        Button(onClick = { com.kartoonmaker.app.data.Updater.openInstallPermissionSettings(ctx) }) { Text("Allow installs") }
                        Spacer(Modifier.width(10.dp))
                        TextButton(onClick = { com.kartoonmaker.app.data.Updater.install(ctx, st.apk) }) { Text("Install update") }
                    }
                }
            }
            is UpdateState.Failed -> {
                Text(st.message, color = Color(0xFFFF8A80))
                TextButton(onClick = { vm.checkUpdates() }) { Text("Try again") }
            }
        }
        if (vm.releases.isNotEmpty()) {
            Section("What's new")
            for (r in vm.releases) {
                val mine = r.build == com.kartoonmaker.app.data.Updater.currentBuild
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(10.dp))
                    .background(if (mine) PanelHi else Bg).padding(10.dp)) {
                    Text("Version 1.0.${r.build}" + (if (mine) "  (installed)" else "") + "  ·  ${r.date}",
                        color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    if (r.notes.isNotBlank()) Text(r.notes, color = TextDim, fontSize = 12.sp)
                }
            }
        }
    }
}

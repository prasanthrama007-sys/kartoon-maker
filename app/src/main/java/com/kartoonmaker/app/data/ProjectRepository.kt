package com.kartoonmaker.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.kartoonmaker.app.model.Project
import java.io.File

data class ProjectSummary(val id: String, val name: String, val updatedAt: Long, val thumb: File?)

class ProjectRepository(private val context: Context) {

    private val root: File get() = File(context.filesDir, "projects").apply { mkdirs() }

    fun dir(projectId: String): File = File(root, projectId).apply { mkdirs() }

    fun file(projectId: String, name: String): File = File(dir(projectId), name)

    fun list(): List<ProjectSummary> = root.listFiles()?.mapNotNull { d ->
        val f = File(d, "project.json")
        if (!f.exists()) return@mapNotNull null
        try {
            val p = ProjectJson.fromJson(f.readText())
            val t = File(d, "thumb.png")
            ProjectSummary(p.id, p.name, p.updatedAt, if (t.exists()) t else null)
        } catch (e: Exception) {
            null
        }
    }?.sortedByDescending { it.updatedAt } ?: emptyList()

    fun load(id: String): Project? = try {
        ProjectJson.fromJson(File(dir(id), "project.json").readText())
    } catch (e: Exception) {
        null
    }

    fun save(p: Project, thumb: Bitmap? = null) {
        p.updatedAt = System.currentTimeMillis()
        val d = dir(p.id)
        val tmp = File(d, "project.json.tmp")
        tmp.writeText(ProjectJson.toJson(p))
        tmp.renameTo(File(d, "project.json"))
        if (thumb != null) {
            File(d, "thumb.png").outputStream().use { thumb.compress(Bitmap.CompressFormat.PNG, 90, it) }
        }
    }

    fun delete(id: String) {
        dir(id).deleteRecursively()
    }

    fun duplicate(id: String): String? {
        val p = load(id) ?: return null
        val fresh = Project(name = p.name + " copy")
        val dst = dir(fresh.id)
        dir(id).listFiles()?.forEach { f -> if (f.isFile) f.copyTo(File(dst, f.name), overwrite = true) }
        val json = org.json.JSONObject(ProjectJson.toJson(p))
        json.put("id", fresh.id)
        json.put("name", fresh.name)
        json.put("updated", System.currentTimeMillis())
        File(dst, "project.json").writeText(json.toString())
        return fresh.id
    }

    /** Copy a picked image into the project, downscaled to at most 1920 px wide. */
    fun importImage(projectId: String, uri: Uri): String? {
        return try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            var sample = 1
            while (opts.outWidth / sample > 2600) sample *= 2
            val bmp = context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
            } ?: return null
            val name = "bg_${System.currentTimeMillis()}.jpg"
            file(projectId, name).outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            name
        } catch (e: Exception) {
            null
        }
    }
}

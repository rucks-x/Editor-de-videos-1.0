package com.vagabundogames.editor.storage

import android.content.Context
import androidx.room.Room
import com.vagabundogames.editor.core.model.AspectRatio
import com.vagabundogames.editor.core.model.Ids
import com.vagabundogames.editor.core.model.Project
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

data class ProjectSummary(
    val id: String,
    val name: String,
    val updatedAt: Long,
    val durationUs: Long,
    val clipCount: Int,
    val coverUri: String?,
    val aspect: String,
)

class ProjectRepository private constructor(context: Context) {

    private val db = Room.databaseBuilder(context.applicationContext, EditorDatabase::class.java, "editor.db")
        .fallbackToDestructiveMigration()
        .build()
    private val dao = db.projects()

    fun observeSummaries(): Flow<List<ProjectSummary>> = dao.observeAll().map { list ->
        list.map { ProjectSummary(it.id, it.name, it.updatedAt, it.durationUs, it.clipCount, it.coverUri, it.aspect) }
    }

    suspend fun load(id: String): Project? = withContext(Dispatchers.IO) {
        dao.get(id)?.let { runCatching { ProjectJson.decode(it.json) }.getOrNull() }
    }

    suspend fun save(project: Project) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val p = project.copy(updatedAt = now, createdAt = if (project.createdAt == 0L) now else project.createdAt)
        dao.upsert(
            ProjectEntity(
                id = p.id,
                name = p.name,
                json = ProjectJson.encode(p),
                createdAt = p.createdAt,
                updatedAt = now,
                durationUs = p.durationUs,
                clipCount = p.clips.size,
                coverUri = p.clips.firstOrNull()?.uri,
                aspect = p.aspect.label,
            ),
        )
    }

    suspend fun create(name: String, aspect: AspectRatio): Project {
        val p = Project(id = Ids.new(), name = name, aspect = aspect)
        save(p)
        return p
    }

    suspend fun delete(id: String) = withContext(Dispatchers.IO) { dao.delete(id) }

    suspend fun rename(id: String, name: String) {
        val p = load(id) ?: return
        save(p.copy(name = name))
    }

    suspend fun duplicate(id: String): Project? {
        val p = load(id) ?: return null
        val copy = p.copy(id = Ids.new(), name = p.name + " (cópia)", createdAt = 0L)
        save(copy)
        return copy
    }

    companion object {
        @Volatile private var instance: ProjectRepository? = null
        fun get(context: Context): ProjectRepository =
            instance ?: synchronized(this) { instance ?: ProjectRepository(context).also { instance = it } }
    }
}

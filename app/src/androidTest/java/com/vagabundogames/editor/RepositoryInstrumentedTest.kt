package com.vagabundogames.editor

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vagabundogames.editor.core.model.AspectRatio
import com.vagabundogames.editor.storage.ProjectRepository
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Executar com: ./gradlew connectedDebugAndroidTest (requer aparelho ou emulador). */
@RunWith(AndroidJUnit4::class)
class RepositoryInstrumentedTest {
    @Test
    fun saveLoadDelete() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val repo = ProjectRepository.get(ctx)
        val p = repo.create("Teste instrumentado", AspectRatio.R1_1)
        assertEquals("Teste instrumentado", repo.load(p.id)?.name)
        repo.delete(p.id)
        assertNull(repo.load(p.id))
    }
}

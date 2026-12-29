package com.eskerra.go.data.r2

import com.eskerra.go.core.model.BinaryManifestEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BinaryManifestStoreTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val root = java.io.File("workspace")

    @Test
    fun `round-trips entries`() {
        val store = BinaryManifestStore(temp.newFolder("files"))
        val entries = listOf(
            BinaryManifestEntry("Assets/a.pdf", "binaries/Assets/a.pdf", 100, "e1"),
            BinaryManifestEntry("b.bin", "binaries/b.bin", 200, "e2")
        )

        store.write(root, entries)

        assertEquals(entries, store.read(root))
    }

    @Test
    fun `missing file reads as empty`() {
        val store = BinaryManifestStore(temp.newFolder("files"))
        assertTrue(store.read(root).isEmpty())
    }

    @Test
    fun `corrupt file reads as empty`() {
        val dir = temp.newFolder("files")
        val store = BinaryManifestStore(dir)
        java.io.File(dir, "binaries-manifest.json").writeText("{ not json")
        assertTrue(store.read(root).isEmpty())
    }

    @Test
    fun `every repository has its own manifest`() {
        val store = BinaryManifestStore(temp.newFolder("files"))
        val added = java.io.File("workspaces/b")
        store.write(root, listOf(BinaryManifestEntry("a.bin", "binaries/a.bin", 1, "e")))

        assertTrue(store.read(added).isEmpty())
        store.write(added, emptyList())
        assertEquals(1, store.read(root).size)
    }
}

package com.eskerra.go.core.deeplink

import com.eskerra.go.core.model.NotePath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeepLinkContractTest {

    @Test
    fun `canonical vault hash matches shared cross-repo test vectors`() {
        val vectors = listOf(
            Triple("git@github.com:Marien/Notes.git", "main", "3b7114f54c1912df"),
            Triple("https://github.com/Marien/Notes.git", "main", "3b7114f54c1912df"),
            Triple("https://github.com/marien/notes.git", "main", "9626f22d1d8aa59b"),
            Triple(
                "https://user:secret@github.com/Marien/Notes/",
                "refs/heads/work/2026",
                "b928656f296825f1"
            ),
            Triple(
                "ssh://git@EXAMPLE.COM:2222/Team/Vault.git",
                "Main",
                "e8f97fd72921df4e"
            ),
            Triple(
                "https://CODEBERG.ORG:443/org/sub/repo.GIT",
                "main",
                "622eb4b86d44a6c7"
            )
        )

        for ((remote, branch, expectedHash) in vectors) {
            assertEquals(
                "Mismatch for remote=$remote branch=$branch",
                expectedHash,
                DeepLinkContract.computeVaultLinkId(remote, branch)
            )
        }
    }

    @Test
    fun `repository path case and branch name both affect vault hash`() {
        val upperRepo = DeepLinkContract.computeVaultLinkId(
            "https://git.example.org/Team/Notes.git",
            "main"
        )
        val lowerRepo = DeepLinkContract.computeVaultLinkId(
            "https://git.example.org/team/notes.git",
            "main"
        )
        val otherBranch = DeepLinkContract.computeVaultLinkId(
            "https://git.example.org/Team/Notes.git",
            "Main"
        )

        assertNotEquals(upperRepo, lowerRepo)
        assertNotEquals(upperRepo, otherBranch)
    }

    @Test
    fun `round-trips unicode, percent-encoding, plus signs, and special characters exactly once`() {
        val paths = listOf(
            "General/Architecture.md",
            "Inbox/2026-01-02 Meeting Notes.md",
            "Café/Notitie — naïve 日本語.md",
            "Notes/100% done + A&B #1 (v2)?.md",
            "Notes/literal%20percent%25.md"
        )
        val remote = "git@github.com:Marien/Notes.git"
        val branch = "main"

        for (path in paths) {
            val built = DeepLinkContract.buildNoteDeepLink(remote, branch, path)
            assertTrue("Expected link for $path", built != null)
            val parsed = DeepLinkContract.parseNoteDeepLink(built)
            assertEquals(
                DeepLinkParseResult.Valid(
                    ParsedNoteDeepLink(
                        vaultId = "3b7114f54c1912df",
                        notePath = NotePath(path)
                    )
                ),
                parsed
            )
        }
    }

    @Test
    fun `matches exact encoded URL contract vectors`() {
        val unicodeLink = DeepLinkContract.buildNoteDeepLink(
            remoteUri = "git@github.com:Marien/Notes.git",
            branch = "main",
            relativePath = "Café/Notitie — naïve 日本語.md"
        )
        assertEquals(
            "https://eskerra.com/open/#v=3b7114f54c1912df" +
                "&p=Caf%C3%A9%2FNotitie%20%E2%80%94%20na%C3%AFve%20%E6%97%A5%E6%9C%AC%E8%AA%9E.md",
            unicodeLink
        )

        val literalPercent = DeepLinkContract.parseNoteDeepLink(
            "https://eskerra.com/open/#v=3b7114f54c1912df&p=Notes%2Fliteral%2520percent%2525.md"
        )
        assertEquals(
            DeepLinkParseResult.Valid(
                ParsedNoteDeepLink(
                    vaultId = "3b7114f54c1912df",
                    notePath = NotePath("Notes/literal%20percent%25.md")
                )
            ),
            literalPercent
        )

        val plusRemainsLiteral = DeepLinkContract.parseNoteDeepLink(
            "https://eskerra.com/open/#v=3b7114f54c1912df&p=Notes%2Fa+b.md"
        )
        assertEquals(
            DeepLinkParseResult.Valid(
                ParsedNoteDeepLink(
                    vaultId = "3b7114f54c1912df",
                    notePath = NotePath("Notes/a+b.md")
                )
            ),
            plusRemainsLiteral
        )
    }

    @Test
    fun `accepts open path with or without trailing slash`() {
        val withoutSlash = DeepLinkContract.parseNoteDeepLink(
            "https://eskerra.com/open#v=3b7114f54c1912df&p=Inbox%2FNote.md"
        )
        assertTrue(withoutSlash is DeepLinkParseResult.Valid)
    }

    @Test
    fun `rejects query params, wrong origin, traversal, excluded dirs, and malformed encoding`() {
        val invalidLinks = listOf(
            "",
            "eskerra://open/#v=3b7114f54c1912df&p=Inbox%2FNote.md",
            "http://eskerra.com/open/#v=3b7114f54c1912df&p=Inbox%2FNote.md",
            "https://evil.example/open/#v=3b7114f54c1912df&p=Inbox%2FNote.md",
            "https://eskerra.com/other/#v=3b7114f54c1912df&p=Inbox%2FNote.md",
            "https://eskerra.com/open/?v=3b7114f54c1912df&p=Inbox%2FNote.md",
            "https://eskerra.com/open/?foo=1#v=3b7114f54c1912df&p=Inbox%2FNote.md",
            "https://eskerra.com/open/#v=3B7114F54C1912DF&p=Inbox%2FNote.md",
            "https://eskerra.com/open/#v=3b7114f5&p=Inbox%2FNote.md",
            "https://eskerra.com/open/#v=3b7114f54c1912df&p=..%2Fsecret.md",
            "https://eskerra.com/open/#v=3b7114f54c1912df&p=.git%2Fconfig.md",
            "https://eskerra.com/open/#v=3b7114f54c1912df&p=.eskerra%2Fsettings-shared.json",
            "https://eskerra.com/open/#v=3b7114f54c1912df&p=Assets%2Fimage.md",
            "https://eskerra.com/open/#v=3b7114f54c1912df&p=Inbox%2FNote.txt",
            "https://eskerra.com/open/#v=3b7114f54c1912df&p=%ZZinvalid.md",
            "https://eskerra.com/open/#v=3b7114f54c1912df&p=Inbox%2FNote.md&extra=1",
            "https://eskerra.com/open/#v=3b7114f54c1912df&v=3b7114f54c1912df&p=Inbox%2FNote.md"
        )

        for (link in invalidLinks) {
            val result = DeepLinkContract.parseNoteDeepLink(link)
            assertTrue(
                "Expected Invalid for '$link', got $result",
                result is DeepLinkParseResult.Invalid
            )
        }
    }

    @Test
    fun `returns null vault id when remote or branch is missing or invalid`() {
        assertNull(DeepLinkContract.computeVaultLinkId(null, "main"))
        assertNull(DeepLinkContract.computeVaultLinkId("", "main"))
        assertNull(DeepLinkContract.computeVaultLinkId("https://github.com/Marien/Notes.git", ""))
        assertNull(DeepLinkContract.computeVaultLinkId("file:///local/path", "main"))
    }
}

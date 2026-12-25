package com.eskerra.go.core.markdown

import com.eskerra.go.core.attachments.AttachmentPaths
import com.eskerra.go.core.model.NoteId
import org.junit.Assert.assertEquals
import org.junit.Test

class EmbedPreprocessTest {

    private fun preprocess(markdown: String) =
        VaultMarkdownPreprocess.preprocessVaultReadonlyMarkdownBody(markdown)

    private fun resolve(src: String) =
        AttachmentPaths.resolveVaultImageLoadTarget(NoteId("Inbox/a.md"), src)

    @Test
    fun imageEmbed_becomesAnImage() {
        assertEquals("![my cat.png](eskerra-embed:my%20cat.png)", preprocess("![[my cat.png]]"))
    }

    @Test
    fun noteEmbed_staysALinkAfterALiteralBang() {
        assertEquals("\\![Note](eskerra-wiki:Note)", preprocess("![[Note]]"))
    }

    @Test
    fun bareEmbedName_resolvesToTheAttachmentsFolder() {
        assertEquals(
            AttachmentPaths.ResolvedImageSrc.Local("Assets/Attachments/my cat.png"),
            resolve("eskerra-embed:my%20cat.png")
        )
    }

    @Test
    fun embedPath_resolvesAgainstTheNote() {
        assertEquals(
            AttachmentPaths.ResolvedImageSrc.Local("Assets/x.png"),
            resolve("eskerra-embed:..%2FAssets%2Fx.png")
        )
    }
}

package com.eskerra.go.core.links

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkMetadataParserTest {

    @Test
    fun prefersOpenGraphAndOrdersImages() {
        val preview = LinkMetadataParser.parse(
            """
            <html><head><title>Some page</title>
              <meta property="og:title" content="Clean &amp; title"/>
              <meta property="og:site_name" content="SiteName"/>
              <meta property="og:image" content="/image.png"/>
              <meta name="twitter:image" content="https://cdn.example.com/t.png"/>
              <link rel="icon" sizes="32x32" href="/icon-32.png"/>
              <link rel="apple-touch-icon" sizes="180x180" href="/apple.png"/>
            </head><body><meta property="og:description" content="body"></body></html>
            """,
            "https://example.com/page"
        )

        assertEquals("Clean & title", preview.title)
        assertEquals("SiteName", preview.siteName)
        assertNull(preview.description)
        assertEquals(
            listOf(
                "https://example.com/image.png",
                "https://cdn.example.com/t.png",
                "https://example.com/apple.png",
                "https://example.com/icon-32.png",
                "https://example.com/favicon.ico"
            ),
            preview.imageUrls
        )
    }

    @Test
    fun fallsBackToTheDocumentTitleAndDecodesNumericEntities() {
        val preview = LinkMetadataParser.parse(
            "<head><title>\n caf&#233; &#x2014; x </title></head>",
            "https://x.nl/"
        )

        assertEquals("café — x", preview.title)
    }
}

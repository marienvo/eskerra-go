package com.eskerra.go.data.notes

import com.eskerra.go.core.model.NoteToken

/** A note's tokens as one flat array of strings, [FIELDS] per token. */
internal object NoteTokenJson {

    const val FIELDS = 8

    fun fields(token: NoteToken): List<String> = listOf(
        token.kind.name,
        token.slug,
        token.stamp,
        token.text,
        token.anchor,
        token.ordinal.toString(),
        token.position.toString(),
        token.display
    )

    fun tokens(fields: List<String>): List<NoteToken> {
        require(fields.size % FIELDS == 0) { "invalid tokens array" }
        return fields.chunked(FIELDS) { f ->
            NoteToken(
                kind = NoteToken.Kind.valueOf(f[0]),
                slug = f[1],
                stamp = f[2],
                text = f[3],
                anchor = f[4],
                ordinal = f[5].toInt(),
                position = f[6].toInt(),
                display = f[7]
            )
        }
    }
}

package com.eskerra.go.data.workspace

import com.eskerra.go.core.model.WorkspaceConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

@Serializable
private data class StoredRepository(
    val name: String,
    val relativePath: String,
    val remoteUri: String? = null,
    val branch: String,
    val setupCompletedAtEpochMs: Long
)

internal object StoredRepositoriesCodec {
    private val json = Json { ignoreUnknownKeys = true }
    private val serializer = ListSerializer(StoredRepository.serializer())

    fun encode(configs: List<WorkspaceConfig>): String = json.encodeToString(
        serializer,
        configs.map {
            StoredRepository(
                it.name,
                it.relativePath,
                it.remoteUri,
                it.branch,
                it.setupCompletedAtEpochMs
            )
        }
    )

    fun decode(raw: String): List<WorkspaceConfig> = json.decodeFromString(serializer, raw).map {
        WorkspaceConfig(
            it.name,
            it.relativePath,
            it.remoteUri,
            it.branch,
            it.setupCompletedAtEpochMs
        )
    }
}

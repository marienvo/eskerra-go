package com.eskerra.go.core.deeplink

import com.eskerra.go.core.model.WorkspaceConfig

sealed interface DeepLinkRepositoryMatch {
    data class Matched(val config: WorkspaceConfig) : DeepLinkRepositoryMatch
    data object NotFound : DeepLinkRepositoryMatch
    data class Ambiguous(val matches: List<WorkspaceConfig>) : DeepLinkRepositoryMatch
}

/**
 * Matches a deep link's vault hash against the repositories configured on this device.
 * Both remote URL and branch participate in the vault hash.
 */
class ResolveDeepLinkRepository {

    operator fun invoke(
        repositories: List<WorkspaceConfig>,
        vaultId: String
    ): DeepLinkRepositoryMatch {
        val matches = repositories.filter { config ->
            DeepLinkContract.computeVaultLinkId(config.remoteUri, config.branch) == vaultId
        }
        return when (matches.size) {
            0 -> DeepLinkRepositoryMatch.NotFound
            1 -> DeepLinkRepositoryMatch.Matched(matches.single())
            else -> DeepLinkRepositoryMatch.Ambiguous(matches)
        }
    }
}

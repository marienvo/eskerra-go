package com.eskerra.go.data.workspace

import com.eskerra.go.core.model.WorkspaceConfig
import java.io.File
import java.util.UUID

/**
 * Path helpers for the repository directories under app-private storage.
 * Mirrors Step 2 writeFile path-safety rules at the workspace root level.
 */
object WorkspacePaths {

    /** The first repository. It keeps this path, and the unscoped keys and files that go with it. */
    const val DEFAULT_RELATIVE_PATH = "workspace"

    /** Holds every further repository, each in a directory of its own. */
    const val ADDED_DIRECTORY = "workspaces"

    private const val SNAPSHOT_DIRECTORY = "cache"

    fun newRelativePath(): String = "$ADDED_DIRECTORY/${UUID.randomUUID()}"

    fun isAdded(relativePath: String): Boolean = relativePath.startsWith("$ADDED_DIRECTORY/")

    /** The [WorkspaceConfig.relativePath] of a repository, from the directory it lives in. */
    fun relativePathOf(workspaceRoot: File): String =
        if (workspaceRoot.absoluteFile.parentFile?.name == ADDED_DIRECTORY) {
            "$ADDED_DIRECTORY/${workspaceRoot.name}"
        } else {
            DEFAULT_RELATIVE_PATH
        }

    /** The name of a stored value that every repository has one of. */
    fun scopedKey(key: String, relativePath: String): String =
        if (isAdded(relativePath)) "$relativePath:$key" else key

    /** Where the snapshots of one repository are kept, outside its own directory. */
    fun snapshotDirectory(filesDir: File, relativePath: String): File {
        val root = File(filesDir, SNAPSHOT_DIRECTORY)
        return if (isAdded(relativePath)) File(root, relativePath) else root
    }

    fun validateRelativePath(relativePath: String): Result<Unit> {
        if (relativePath.isBlank()) {
            return Result.failure(IllegalArgumentException("Workspace path must not be blank"))
        }
        if (File(relativePath).isAbsolute) {
            return Result.failure(IllegalArgumentException("Workspace path must be relative"))
        }
        if (relativePath.split('/', '\\').any { it == ".." }) {
            return Result.failure(
                IllegalArgumentException("Workspace path must not contain '..' segments")
            )
        }
        return Result.success(Unit)
    }

    fun resolve(filesDir: File, relativePath: String): Result<File> {
        validateRelativePath(relativePath).getOrElse { return Result.failure(it) }
        val resolved = File(filesDir, relativePath).canonicalFile
        if (!isInsideFilesDir(filesDir, resolved)) {
            return Result.failure(
                IllegalArgumentException("Workspace path escapes app-private storage")
            )
        }
        return Result.success(resolved)
    }

    fun isInsideFilesDir(filesDir: File, resolved: File): Boolean {
        val base = filesDir.canonicalFile
        val target = resolved.canonicalFile
        return target == base || target.path.startsWith(base.path + File.separator)
    }

    fun isValidGitWorkspace(dir: File): Boolean {
        val gitDir = File(dir, ".git")
        return gitDir.isDirectory &&
            File(gitDir, "HEAD").isFile &&
            File(gitDir, "objects").isDirectory &&
            File(gitDir, "refs").isDirectory
    }

    fun ensureEmptyDirectory(dir: File): Result<Unit> {
        if (dir.exists() && dir.listFiles()?.isNotEmpty() == true) {
            return Result.failure(IllegalStateException("Workspace directory is not empty"))
        }
        if (!dir.exists() && !dir.mkdirs()) {
            return Result.failure(IllegalStateException("Failed to create workspace directory"))
        }
        if (dir.listFiles()?.isNotEmpty() == true) {
            return Result.failure(IllegalStateException("Workspace directory is not empty"))
        }
        return Result.success(Unit)
    }

    fun removeWorkspaceDirectory(filesDir: File, relativePath: String) {
        resolve(filesDir, relativePath).getOrNull()
            ?.takeIf { it.exists() }
            ?.deleteRecursively()
    }
}

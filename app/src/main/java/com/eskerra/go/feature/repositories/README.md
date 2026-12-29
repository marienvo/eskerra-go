# feature/repositories

## Purpose

More → Repositories: which repositories are on the device, how the sync of each
stands, and the way to switch to, add or remove one. The rules are in
[`specs/architecture/repositories.md`](../../../../../../../../../specs/architecture/repositories.md).

## Key files

- `RepositoriesScreen.kt` — stateless list and the removal question.
- `RepositoriesViewModel.kt` — the removal only: counts what is not pushed, asks, removes.
- `RepositoryStatus.kt` — one row; `app/RepositoryStatuses.kt` derives them from the
  stored repositories and their sync records, also for the dot on More.

## State owner

The list belongs to `WorkspaceStore`. Switching belongs to `AppGateViewModel`, because this
screen and its ViewModel end when it succeeds. Adding uses the form of `feature/setup`.

## Tests to run

`./scripts/gradle.sh :app:testDebugUnitTest --tests "com.eskerra.go.feature.repositories.*"`

`core/usecase/RepositoryLifecycleTest` covers adding, switching and removing on real files.

## What not to touch

- **Never confirm a removal before its loss is known**, and never show a failed count as zero.
- **Do not switch from this ViewModel.** Its scope is cancelled halfway.

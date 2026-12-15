package com.jetpackduba.gitnuro.updates

import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UpdatesRepository @Inject constructor() {
    // MadiGit has no update feed configured yet.
    val hasUpdatesFlow = flowOf<Update?>(null)
}
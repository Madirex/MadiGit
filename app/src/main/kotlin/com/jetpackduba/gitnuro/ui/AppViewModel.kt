package com.jetpackduba.gitnuro.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jetpackduba.gitnuro.di.TabComponent
import java.nio.file.Path
import com.jetpackduba.gitnuro.domain.repositories.GlobalSettingsRepository
import com.jetpackduba.gitnuro.domain.repositories.TabsOpenRepository
import com.jetpackduba.gitnuro.domain.usecases.CleanRepositoriesResourcesUseCase
import com.jetpackduba.gitnuro.ui.components.TabInformation
import com.jetpackduba.gitnuro.domain.AppFilesManager
import com.jetpackduba.gitnuro.ui.components.RepositoryTabs
import com.jetpackduba.gitnuro.ui.components.TabLayoutState
import com.jetpackduba.gitnuro.ui.components.tabId
import com.jetpackduba.gitnuro.ui.components.tabRoot
import com.jetpackduba.gitnuro.viewmodels.RepositoryTabViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AppViewModel @Inject constructor(
    private val tabsOpenRepository: TabsOpenRepository,
    private val tabComponentFactory: TabComponent.Factory,
    private val cleanRepositoriesResourcesUseCase: CleanRepositoriesResourcesUseCase,
) : ViewModel() {
    val tabs: StateFlow<List<TabInformation<RepositoryTabViewModel>>>
        field = MutableStateFlow<List<TabInformation<RepositoryTabViewModel>>>(emptyList())

    val currentTab: StateFlow<TabInformation<RepositoryTabViewModel>?>
        field = MutableStateFlow<TabInformation<RepositoryTabViewModel>?>(null)

    private val closedTabs = ClosedTabHistory()
    internal val tabLayout by lazy {
        TabLayoutState(RepositoryTabs(AppFilesManager().getAppFolder().resolve("madigit-tabs.properties")))
    }
    private var emptyFallback: TabInformation<RepositoryTabViewModel>? = null

    fun reopenClosedTab() {
        val closed = closedTabs.pop() ?: return
        val previous = tabs.value
        val fallback = previous.singleOrNull()?.takeIf {
            it === emptyFallback && it.data.tabPath == null && tabId(null, it, emptySet()) !in tabLayout.saved.styles
        }
        val open = if (fallback == null) previous else emptyList()
        when (closed) {
            is ClosedTabHistory.Repository -> {
                val restored = newAppTab2(closed.path)
                tabs.value = open.toMutableList().apply { add(closed.index.coerceAtMost(size), restored) }
                selectTab(restored)
            }
            is ClosedTabHistory.Group -> {
                val byId = linkedMapOf<String, TabInformation<RepositoryTabViewModel>>()
                for (tab in open) byId[tabId(tabRoot(tab.data.tabPath), tab, byId.keys)] = tab
                val restored = closed.snapshot.restore(tabLayout.saved, byId,
                    create = { path -> newAppTab2(path, closed.snapshot.key) },
                    blankId = { tab -> tabId(null, tab, emptySet()) })
                tabLayout.applyLayout(restored.layout)
                tabs.value = restored.tabs
                selectTab(restored.selected)
            }
        }
        emptyFallback = null
        fallback?.data?.dispose()
    }

    suspend fun loadPersistedTabs() {
        val repositoriesSaved = tabsOpenRepository.openTabs.firstOrNull().orEmpty()
        val repositoriesList = repositoriesSaved.map { path ->
            newAppTab2(
                path = path,
            )
        }

        tabs.value = repositoriesList.ifEmpty { listOf(newAppTab2()) }

        val latestSelectedTabIndex = tabsOpenRepository.selectedTabIndex.firstOrNull() ?: -1

        currentTab.value = when (latestSelectedTabIndex < 0) {
            true -> tabs.value.first()
            false -> tabs.value.getOrNull(latestSelectedTabIndex) ?: tabs.value.first()
        }
    }

    suspend fun addNewTabFromPath(path: String, selectTab: Boolean, tabToBeReplacedPath: RepositoryTabViewModel? = null) {
        val tabToBeReplaced = tabs
            .value
            .firstOrNull {
                it.data == tabToBeReplacedPath
            }

        val newTab = newAppTab2(
            path = path,
        )

        tabs.update {
            val newTabsList = it.toMutableList()

            if (tabToBeReplaced != null) {
                val index = newTabsList.indexOf(tabToBeReplaced)
                newTabsList[index] = newTab
            } else {
                newTabsList.add(newTab)
            }

            newTabsList
        }

        if (selectTab) {
            currentTab.value = newTab
        }

        updatePersistedTabs()
    }

    fun openRepositories(paths: List<Path>, welcome: RepositoryTabViewModel) {
        val existing = tabs.value
        val index = existing.indexOfFirst { it.data === welcome }
        if (index < 0 || currentTab.value?.data !== welcome || welcome.tabPath != null) return

        val opened = existing.mapNotNull { tab ->
            val path = tab.data.tabPath?.let { Path.of(it).toAbsolutePath().normalize() } ?: return@mapNotNull null
            (if (path.fileName?.toString() == ".git") path.parent else path) to tab
        }.toMap()
        val additions = paths.filterNot { it in opened }.map { newAppTab2(it.toString(), welcome.initialGroup) }
        if (additions.isEmpty()) {
            paths.firstOrNull()?.let { opened[it]?.let(::selectTab) }
            return
        }

        tabs.value = existing.toMutableList().apply {
            removeAt(index)
            addAll(index, additions)
        }
        selectTab(additions.first())
        welcome.dispose()
    }

    fun selectTab(tab: TabInformation<RepositoryTabViewModel>) {
        currentTab.value = tab

        viewModelScope.launch {
            updatePersistedTabs()
        }
    }

    internal fun groupDeleted(snapshot: ClosedGroup, candidates: Set<TabInformation<RepositoryTabViewModel>>) {
        closedTabs.record(ClosedTabHistory.Group(snapshot))
        if (candidates.isEmpty()) return
        val before = tabs.value
        // Recheck the live path so an opening repository is never closed as a placeholder.
        val closing = before.filter { it in candidates && it.data.tabPath == null }.toSet()
        if (closing.isEmpty()) return
        val remaining = before.filterNot { it in closing }.ifEmpty {
            listOf(newAppTab2().also { emptyFallback = it })
        }
        val active = currentTab.value
        tabs.value = remaining
        if (active in closing) {
            currentTab.value = remaining[before.indexOf(active).coerceIn(0, remaining.lastIndex)]
        }
        closing.forEach { it.data.dispose() }
        viewModelScope.launch { updatePersistedTabs() }
    }

    fun closeTab(tab: TabInformation<RepositoryTabViewModel>) = viewModelScope.launch {
        val tabsList = tabs.value.toMutableList()
        val index = tabsList.indexOf(tab)
        if (index < 0) return@launch
        closedTabs.record(tab.data.tabPath, index)
        var newCurrentTab: TabInformation<RepositoryTabViewModel>? = null
        tab.data.dispose()

        if (currentTab.value == tab) {


            if (tabsList.count() == 1) {
                newCurrentTab = newAppTab2()
                emptyFallback = newCurrentTab
            } else if (index > 0) {
                newCurrentTab = tabsList[index - 1]
            } else if (index == 0) {
                newCurrentTab = tabsList[1]
            }
        }

        tabsList.remove(tab)

        if (newCurrentTab != null) {
            if (!tabsList.contains(newCurrentTab)) {
                tabsList.add(newCurrentTab)
            }

            tabs.value = tabsList
            currentTab.value = newCurrentTab
        } else {
            tabs.value = tabsList
        }

        val remainingTabs = tabsList.mapNotNull {
            if (it.data.isLoaded) {
                it.data.repositoryPath.value
            } else {
                null
            }
        }

        cleanRepositoriesResourcesUseCase(remainingTabs)

        updatePersistedTabs()
        System.gc()
    }

    suspend fun updatePersistedTabs() {
        val tabsToPersist = tabs
            .value
            .mapNotNull {
                it to (it.data.tabPath ?: return@mapNotNull null)
            }

        val paths = tabsToPersist.map { it.second }
        tabsOpenRepository.updateOpenTabs(paths)
        tabsOpenRepository.updateSelectedTabIndex(tabsToPersist.indexOfFirst { it.first == currentTab.value })
    }

    fun addNewEmptyTab() = addEmptyTabInGroup(null)

    internal fun addEmptyTabInGroup(group: String?) {
        val newTab = newAppTab2(group = group)

        tabs.update {
            it.toMutableList().apply {
                add(newTab)
            }
        }

        currentTab.value = newTab
    }

    private fun newAppTab2(path: String? = null, group: String? = null): TabInformation<RepositoryTabViewModel> {
        val tabComponent: TabComponent = tabComponentFactory.create()
        val viewModel = tabComponent
            .repositoryTabViewModelFactory()
            .create(path)

        viewModel.initialGroup = group
        return TabInformation(viewModel)
    }

    fun onMoveTab(fromIndex: Int, toIndex: Int) = viewModelScope.launch {
        tabs.update {
            it.toMutableList().apply {
                add(toIndex, removeAt(fromIndex))
            }
        }

        updatePersistedTabs()
    }
}

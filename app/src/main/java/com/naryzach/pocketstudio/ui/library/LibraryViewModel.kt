package com.naryzach.pocketstudio.ui.library

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.naryzach.pocketstudio.AppContainer
import com.naryzach.pocketstudio.data.db.IdeaRow
import com.naryzach.pocketstudio.data.db.StorageTotals
import com.naryzach.pocketstudio.data.db.TagCount
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class LibraryViewModel(private val c: AppContainer) : ViewModel() {
    val query = MutableStateFlow("")
    val tagFilter = MutableStateFlow<String?>(null)
    val favoritesOnly = MutableStateFlow(false)

    /** Null until the first load, so the screen can tell "still loading" from "nothing here". */
    val rows: StateFlow<List<IdeaRow>?> = query.debounce(150)
        .flatMapLatest { q -> c.repo.rows(q, false) }
        .combine(tagFilter) { rows, tag -> if (tag == null) rows else rows.filter { r -> r.tagsCsv?.split(',')?.contains(tag) == true } }
        .combine(favoritesOnly) { rows, fav -> if (fav) rows.filter { it.favorite } else rows }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val tags: StateFlow<List<TagCount>> = c.repo.tagCounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val storage: StateFlow<StorageTotals> = c.repo.storage().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StorageTotals(0, 0))

    fun toggleFavorite(row: IdeaRow) { viewModelScope.launch { c.repo.setFavorite(row.id, !row.favorite) } }

    fun trash(row: IdeaRow) { viewModelScope.launch { c.player.release(); c.repo.trash(row.id) } }
    fun restore(row: IdeaRow) { viewModelScope.launch { c.repo.restore(row.id) } }
}

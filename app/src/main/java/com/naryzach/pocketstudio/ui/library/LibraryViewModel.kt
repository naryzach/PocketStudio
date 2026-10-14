package com.naryzach.pocketstudio.ui.library

import android.net.Uri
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
    val showTrash = MutableStateFlow(false)

    /** Null until the first load, so the screen can tell "still loading" from "nothing here". */
    val rows: StateFlow<List<IdeaRow>?> = combine(query.debounce(150), showTrash) { q, trash -> q to trash }
        .flatMapLatest { (q, trash) -> c.repo.rows(q, trash) }
        .combine(tagFilter) { rows, tag -> if (tag == null) rows else rows.filter { r -> r.tagsCsv?.split(',')?.contains(tag) == true } }
        .combine(favoritesOnly) { rows, fav -> if (fav) rows.filter { it.favorite } else rows }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val tags: StateFlow<List<TagCount>> = c.repo.tagCounts().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val storage: StateFlow<StorageTotals> = c.repo.storage().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StorageTotals(0, 0))

    fun toggleFavorite(row: IdeaRow) { viewModelScope.launch { c.repo.setFavorite(row.id, !row.favorite) } }

    fun trash(row: IdeaRow, then: () -> Unit = {}) { viewModelScope.launch { c.player.release(); c.repo.trash(row.id); then() } }
    fun restore(row: IdeaRow) { viewModelScope.launch { c.repo.restore(row.id) } }
    fun deleteForever(row: IdeaRow) { viewModelScope.launch { c.player.release(); c.repo.deleteForever(row.id) } }

    /** Imports each picked audio file as its own idea. [done] gets the ids that worked and the number that didn't. */
    fun import(uris: List<Uri>, done: (List<String>, Int) -> Unit) {
        viewModelScope.launch {
            val ok = ArrayList<String>()
            var failed = 0
            for (u in uris) c.repo.importAudio(null, u).onSuccess { ok.add(it.ideaId) }.onFailure { failed++ }
            done(ok, failed)
        }
    }
}

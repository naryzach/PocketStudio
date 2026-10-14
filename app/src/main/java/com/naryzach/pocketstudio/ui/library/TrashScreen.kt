@file:OptIn(ExperimentalMaterial3Api::class)

package com.naryzach.pocketstudio.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.naryzach.pocketstudio.AppContainer
import com.naryzach.pocketstudio.data.db.IdeaRow
import com.naryzach.pocketstudio.ui.components.EmptyState
import com.naryzach.pocketstudio.ui.containerViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class TrashViewModel(private val c: AppContainer) : ViewModel() {
    val rows: StateFlow<List<IdeaRow>?> = c.repo.rows("", true).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    fun restore(row: IdeaRow) { viewModelScope.launch { c.repo.restore(row.id) } }
    fun deleteForever(row: IdeaRow) { viewModelScope.launch { c.player.release(); c.repo.deleteForever(row.id) } }
}

/** Sessions that were thrown away. They stay for 30 days, then go for good. */
@Composable
fun TrashScreen(onBack: () -> Unit) {
    val vm = containerViewModel { TrashViewModel(it) }
    val rows by vm.rows.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf<IdeaRow?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = { Text("Trash") },
            )
        },
    ) { padding ->
        val list = rows
        when {
            list == null -> Unit
            list.isEmpty() -> EmptyState("Trash is empty", "Sessions you delete stay here for 30 days.", Modifier.padding(padding))
            else -> LazyColumn(
                Modifier.padding(padding), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(list, key = { it.id }) { row ->
                    IdeaCard(
                        row = row, trash = true, onOpen = {}, onFavorite = {}, onTrash = {},
                        onRestore = { vm.restore(row) }, onDeleteForever = { confirm = row },
                    )
                }
            }
        }
    }

    confirm?.let { row ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Delete for good?") },
            text = { Text("\"${row.title}\" and its recordings will be removed from this phone. A backup copy, if you made one, is not touched.") },
            confirmButton = { TextButton(onClick = { confirm = null; vm.deleteForever(row) }) { Text("Delete forever") } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

package com.naryzach.pocketstudio.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.naryzach.pocketstudio.AppContainer
import com.naryzach.pocketstudio.PocketApp

@Composable
fun rememberContainer(): AppContainer = (LocalContext.current.applicationContext as PocketApp).container

/** A ViewModel built from the shared [AppContainer]; [key] separates instances of the same class (one per idea). */
@Composable
inline fun <reified VM : ViewModel> containerViewModel(key: String? = null, crossinline create: (AppContainer) -> VM): VM {
    val container = rememberContainer()
    return viewModel(key = key, factory = viewModelFactory { initializer { create(container) } })
}

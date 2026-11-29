package com.example.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.local.ProjectRepository
import com.example.data.remote.GooglePhotosConnectionDto
import com.example.domain.model.StoryMode
import com.example.domain.model.StoryProject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(
    private val repository: ProjectRepository
) : ViewModel() {

    val projects: StateFlow<List<StoryProject>> = repository.observeAllProjects()
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = emptyList()
        )

    val googlePhotosConnection: StateFlow<GooglePhotosConnectionDto?> =
        repository.observeGooglePhotosConnection()
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = null
            )

    private val _syncMessage = MutableStateFlow<String?>(null)
    val syncMessage: StateFlow<String?> = _syncMessage.asStateFlow()

    fun dismissSyncMessage() {
        _syncMessage.value = null
    }

    fun createProject(mode: StoryMode, onCreated: (String) -> Unit) {
        viewModelScope.launch {
            val created = repository.createProject(mode)
            onCreated(created.id)
        }
    }

    fun deleteProject(projectId: String) {
        viewModelScope.launch {
            repository.deleteProject(projectId)
        }
    }

    fun recordGooglePhotosConnected(importedCount: Int) {
        viewModelScope.launch {
            repository.recordGooglePhotosImport(importedCount, "Google Fotos")
            _syncMessage.value = if (importedCount > 0) {
                "Google Fotos conectado ($importedCount elemento(s) vinculado(s))."
            } else {
                "Selector de Google Fotos listo para importar recuerdos."
            }
        }
    }

    fun syncAfterSignIn(uid: String) {
        viewModelScope.launch {
            repository.syncLocalAndCloudOnSignIn(uid)
                .onSuccess { count ->
                    _syncMessage.value = if (count > 0) {
                        "$count proyecto(s) sincronizado(s) con tu cuenta de Google."
                    } else {
                        "Cuenta de Google conectada."
                    }
                }
        }
    }

    companion object {
        fun provideFactory(repository: ProjectRepository): ViewModelProvider.Factory = viewModelFactory {
            initializer { HomeViewModel(repository) }
        }
    }
}

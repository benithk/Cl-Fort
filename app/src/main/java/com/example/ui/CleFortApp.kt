package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.model.UiState
import com.example.data.model.VaultEntry
import com.example.data.preferences.AppPreferences
import com.example.data.preferences.AppPreferencesRepository
import com.example.data.repository.VaultRepository
import com.example.ui.audit.AuditScreen
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutFromGoogle
import com.example.ui.components.copySecretToClipboard
import com.example.ui.generator.GeneratorScreen
import com.example.ui.lock.MasterPasswordScreen
import com.example.ui.settings.SettingsScreen
import com.example.ui.vault.EntryDetailSheet
import com.example.ui.vault.EntryEditorSheet
import com.example.ui.vault.VaultScreen
import com.example.ui.viewmodel.VaultViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private enum class CleFortTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
) {
    VAULT("Coffre", Icons.Rounded.Key, Icons.Outlined.Key, "tab_vault"),
    GENERATOR("Générer", Icons.Rounded.AutoFixHigh, Icons.Outlined.AutoFixHigh, "tab_generator"),
    AUDIT("Audit", Icons.Rounded.Shield, Icons.Outlined.Shield, "tab_audit"),
    SETTINGS("Réglages", Icons.Rounded.Settings, Icons.Outlined.Settings, "tab_settings"),
}

@Composable
fun CleFortApp(
    preferences: AppPreferences,
    preferencesRepository: AppPreferencesRepository,
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val auth = Firebase.auth
        val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
            currentUser = firebaseAuth.currentUser
        }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedVaultHost(
                currentUserId = user.uid,
                currentUserEmail = user.email,
                preferences = preferences,
                preferencesRepository = preferencesRepository,
            )
        }
    }
}

@Composable
private fun AuthenticatedVaultHost(
    currentUserId: String,
    currentUserEmail: String?,
    preferences: AppPreferences,
    preferencesRepository: AppPreferencesRepository,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val vaultViewModel: VaultViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                VaultViewModel(
                    repository = VaultRepository(db),
                    currentUserId = currentUserId,
                    currentUserEmail = currentUserEmail,
                )
            }
        },
    )

    val configState by vaultViewModel.vaultConfigState.collectAsStateWithLifecycle()
    val entriesState by vaultViewModel.entriesState.collectAsStateWithLifecycle()
    val isUnlocked by vaultViewModel.isUnlocked.collectAsStateWithLifecycle()
    val lockActionState by vaultViewModel.lockActionState.collectAsStateWithLifecycle()
    val mutationBusy by vaultViewModel.mutationBusy.collectAsStateWithLifecycle()
    val snackbarMessage by vaultViewModel.snackbarMessage.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val lifecycleOwner = LocalLifecycleOwner.current

    // Auto-lock on background timeout
    DisposableEffect(lifecycleOwner, preferences.autoLockMinutes) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> vaultViewModel.onAppPaused()
                Lifecycle.Event.ON_START -> vaultViewModel.onAppResumed(preferences.autoLockMinutes)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(snackbarMessage) {
        val msg = snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vaultViewModel.consumeSnackbar()
    }

    fun performSignOut() {
        signOutFromGoogle(
            credentialManager = credentialManager,
            scope = scope,
            onBeforeSignOut = { vaultViewModel.lockVault() },
        )
    }

    when (val cfg = configState) {
        is UiState.Loading -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = "Connexion au coffre-fort…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        is UiState.Error -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Impossible de joindre votre coffre",
                        style = MaterialTheme.typography.headlineSmall,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = cfg.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }

        is UiState.Success -> {
            val vaultConfig = cfg.data
            if (vaultConfig == null || !isUnlocked) {
                MasterPasswordScreen(
                    existingConfig = vaultConfig,
                    userEmail = currentUserEmail,
                    actionState = lockActionState,
                    onSetupSubmit = { pass, confirm -> vaultViewModel.setupMasterPassword(pass, confirm) },
                    onUnlockSubmit = { pass, existing -> vaultViewModel.unlockVault(pass, existing) },
                    onClearError = { vaultViewModel.clearLockError() },
                    onSignOut = { performSignOut() },
                )
            } else {
                var selectedTab by remember { mutableStateOf(CleFortTab.VAULT) }
                var selectedEntryForDetail by remember { mutableStateOf<VaultEntry?>(null) }
                var showEditorSheet by remember { mutableStateOf(false) }
                var editingEntry by remember { mutableStateOf<VaultEntry?>(null) }
                var editorInitialPassword by remember { mutableStateOf("") }
                var editorInitialNotes by remember { mutableStateOf("") }

                // Keep detail view synced with live Firestore updates
                val liveEntries = (entriesState as? UiState.Success)?.data.orEmpty()
                val currentDetailEntry = selectedEntryForDetail?.let { sel ->
                    liveEntries.firstOrNull { it.id == sel.id }
                }
                val auditReport = remember(liveEntries) { vaultViewModel.computeAuditReport(liveEntries) }

                BackHandler(enabled = selectedTab != CleFortTab.VAULT) {
                    selectedTab = CleFortTab.VAULT
                }

                fun copySensitive(label: String, value: String) {
                    copySecretToClipboard(
                        context = context,
                        label = label,
                        text = value,
                        isSensitive = true,
                        clearAfterSeconds = preferences.clipboardClearSeconds,
                    )
                    val clearMsg = if (preferences.clipboardClearSeconds > 0) {
                        "$label copié • effacé dans ${preferences.clipboardClearSeconds} s"
                    } else {
                        "$label copié dans le presse-papiers"
                    }
                    vaultViewModel.showMessage(clearMsg)
                }

                fun openCreateEditor(prefilledPassword: String = "") {
                    editingEntry = null
                    editorInitialPassword = prefilledPassword
                    editorInitialNotes = ""
                    showEditorSheet = true
                }

                fun openEditEditor(entry: VaultEntry) {
                    editingEntry = entry
                    editorInitialPassword = vaultViewModel.decryptPassword(entry).orEmpty()
                    editorInitialNotes = vaultViewModel.decryptNotes(entry)
                    selectedEntryForDetail = null
                    showEditorSheet = true
                }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val useRail = maxWidth >= 600.dp

                    Scaffold(
                        containerColor = MaterialTheme.colorScheme.background,
                        contentWindowInsets = WindowInsets.safeDrawing,
                        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                        floatingActionButton = {
                            if (selectedTab == CleFortTab.VAULT) {
                                FloatingActionButton(
                                    onClick = { openCreateEditor() },
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    shape = RoundedCornerShape(18.dp),
                                    modifier = Modifier.testTag("add_entry_fab"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = "Ajouter un identifiant",
                                        modifier = Modifier.size(26.dp),
                                    )
                                }
                            }
                        },
                        bottomBar = {
                            if (!useRail) {
                                NavigationBar(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    tonalElevation = 0.dp,
                                    modifier = Modifier.navigationBarsPadding(),
                                ) {
                                    CleFortTab.entries.forEach { tab ->
                                        val isSelected = selectedTab == tab
                                        NavigationBarItem(
                                            selected = isSelected,
                                            onClick = { selectedTab = tab },
                                            icon = {
                                                Icon(
                                                    imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = tab.label,
                                                )
                                            },
                                            label = { Text(tab.label, maxLines = 1) },
                                            colors = NavigationBarItemDefaults.colors(
                                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            ),
                                            modifier = Modifier.testTag(tab.testTag),
                                        )
                                    }
                                }
                            }
                        },
                    ) { innerPadding ->
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding),
                        ) {
                            if (useRail) {
                                NavigationRail(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
                                ) {
                                    Spacer(Modifier.height(12.dp))
                                    CleFortTab.entries.forEach { tab ->
                                        val isSelected = selectedTab == tab
                                        NavigationRailItem(
                                            selected = isSelected,
                                            onClick = { selectedTab = tab },
                                            icon = {
                                                Icon(
                                                    imageVector = if (isSelected) tab.selectedIcon else tab.unselectedIcon,
                                                    contentDescription = tab.label,
                                                )
                                            },
                                            label = { Text(tab.label) },
                                            modifier = Modifier.testTag(tab.testTag),
                                        )
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize(),
                                contentAlignment = Alignment.TopCenter,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .widthIn(max = 720.dp),
                                ) {
                                    when (selectedTab) {
                                        CleFortTab.VAULT -> VaultScreen(
                                            entriesState = entriesState,
                                            auditReport = auditReport,
                                            onEntryClick = { selectedEntryForDetail = it },
                                            onQuickCopyPassword = { entry ->
                                                val pwd = vaultViewModel.decryptPassword(entry)
                                                if (pwd != null) {
                                                    copySensitive("Mot de passe", pwd)
                                                } else {
                                                    vaultViewModel.showMessage("Impossible de déchiffrer ce mot de passe.")
                                                }
                                            },
                                            onAddClick = { openCreateEditor() },
                                            onOpenAudit = { selectedTab = CleFortTab.AUDIT },
                                            onLockVault = { vaultViewModel.lockVault() },
                                        )

                                        CleFortTab.GENERATOR -> GeneratorScreen(
                                            onCopyPassword = { pwd -> copySensitive("Mot de passe généré", pwd) },
                                            onUseInNewEntry = { pwd ->
                                                selectedTab = CleFortTab.VAULT
                                                openCreateEditor(prefilledPassword = pwd)
                                            },
                                        )

                                        CleFortTab.AUDIT -> AuditScreen(
                                            report = auditReport,
                                            onEntryClick = { selectedEntryForDetail = it },
                                        )

                                        CleFortTab.SETTINGS -> SettingsScreen(
                                            userEmail = currentUserEmail,
                                            vaultConfig = vaultConfig,
                                            preferences = preferences,
                                            isBusy = mutationBusy,
                                            onToggleDarkTheme = { enabled ->
                                                scope.launch { preferencesRepository.setDarkTheme(enabled) }
                                            },
                                            onToggleScreenshotProtection = { enabled ->
                                                scope.launch { preferencesRepository.setScreenshotProtection(enabled) }
                                            },
                                            onSelectAutoLockMinutes = { mins ->
                                                scope.launch { preferencesRepository.setAutoLockMinutes(mins) }
                                            },
                                            onSelectClipboardClearSeconds = { secs ->
                                                scope.launch { preferencesRepository.setClipboardClearSeconds(secs) }
                                            },
                                            onChangeMasterPassword = { cur, newPass, conf, onRes ->
                                                vaultViewModel.changeMasterPassword(cur, newPass, conf) { ok, msg ->
                                                    if (ok) vaultViewModel.showMessage(msg)
                                                    onRes(ok, msg)
                                                }
                                            },
                                            onLockVault = { vaultViewModel.lockVault() },
                                            onSignOut = { performSignOut() },
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Entry Detail Modal Sheet
                    if (currentDetailEntry != null) {
                        val plainPassword = remember(currentDetailEntry.id, currentDetailEntry.encryptedPassword) {
                            vaultViewModel.decryptPassword(currentDetailEntry).orEmpty()
                        }
                        val plainNotes = remember(currentDetailEntry.id, currentDetailEntry.encryptedNotes) {
                            vaultViewModel.decryptNotes(currentDetailEntry)
                        }
                        EntryDetailSheet(
                            entry = currentDetailEntry,
                            decryptedPassword = plainPassword,
                            decryptedNotes = plainNotes,
                            onDismiss = { selectedEntryForDetail = null },
                            onToggleFavorite = { vaultViewModel.toggleFavorite(currentDetailEntry) },
                            onCopyUsername = {
                                copySecretToClipboard(
                                    context = context,
                                    label = "Identifiant",
                                    text = currentDetailEntry.username,
                                    isSensitive = false,
                                    clearAfterSeconds = 0,
                                )
                                vaultViewModel.showMessage("Identifiant copié dans le presse-papiers")
                            },
                            onCopyPassword = { copySensitive("Mot de passe", plainPassword) },
                            onCopyNotes = { copySensitive("Notes", plainNotes) },
                            onEdit = { openEditEditor(currentDetailEntry) },
                            onDelete = {
                                vaultViewModel.deleteEntry(currentDetailEntry) {
                                    selectedEntryForDetail = null
                                }
                            },
                        )
                    }

                    // Create / Edit Entry Modal Sheet
                    if (showEditorSheet) {
                        EntryEditorSheet(
                            editingEntry = editingEntry,
                            initialPassword = editorInitialPassword,
                            initialNotes = editorInitialNotes,
                            isBusy = mutationBusy,
                            onDismiss = {
                                if (!mutationBusy) {
                                    showEditorSheet = false
                                    editingEntry = null
                                }
                            },
                            onSave = { title, username, password, url, category, notes, favorite ->
                                val target = editingEntry
                                if (target == null) {
                                    vaultViewModel.addEntry(
                                        title = title,
                                        username = username,
                                        password = password,
                                        websiteUrl = url,
                                        category = category,
                                        notes = notes,
                                        favorite = favorite,
                                    ) { ok ->
                                        if (ok) {
                                            showEditorSheet = false
                                            editingEntry = null
                                        }
                                    }
                                } else {
                                    vaultViewModel.updateEntry(
                                        existing = target,
                                        title = title,
                                        username = username,
                                        password = password,
                                        websiteUrl = url,
                                        category = category,
                                        notes = notes,
                                        favorite = favorite,
                                    ) { ok ->
                                        if (ok) {
                                            showEditorSheet = false
                                            editingEntry = null
                                        }
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

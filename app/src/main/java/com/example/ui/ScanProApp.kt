package com.example.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.core.BiometricLockHelper
import com.example.core.PreferencesManager
import com.example.core.UserPreferences
import com.example.core.authStateFlow
import com.example.core.findActivity
import com.example.core.signOut
import com.example.data.AiAssistantRepository
import com.example.data.LocalGuestStore
import com.example.data.ScanRepository
import com.example.engine.OcrEngine
import com.example.engine.PdfToolkitEngine
import com.example.model.EnhancementFilter
import com.example.model.PdfToolType
import com.example.model.ScanDocument
import com.example.model.UiState
import com.example.ui.components.AppLockScreen
import com.example.ui.screens.AiAssistantScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CloudStorageScreen
import com.example.ui.screens.CropEditorScreen
import com.example.ui.screens.DocumentActionSheet
import com.example.ui.screens.DocumentLibraryScreen
import com.example.ui.screens.FolderManagerScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.ImageEnhancementScreen
import com.example.ui.screens.MultiPagePreviewScreen
import com.example.ui.screens.OcrResultsScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PdfEditorScreen
import com.example.ui.screens.PdfToolsScreen
import com.example.ui.screens.PdfViewerScreen
import com.example.ui.screens.PrivacySecurityScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.ScannerCameraScreen
import com.example.ui.screens.SearchScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SplashScreen
import com.example.ui.screens.SubscriptionPlansScreen
import com.example.ui.theme.ScanProTheme
import com.example.ui.viewmodel.AiAssistantViewModel
import com.example.ui.viewmodel.PdfToolkitViewModel
import com.example.ui.viewmodel.ScannerViewModel
import com.example.ui.viewmodel.WorkspaceViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

private object Routes {
    const val HOME = "home"
    const val DOCUMENTS = "documents"
    const val AI_TOOLS = "ai_tools"
    const val PDF_TOOLS = "pdf_tools"
    const val PROFILE = "profile"
    const val SCANNER_CAMERA = "scanner_camera"
    const val CROP_EDITOR = "crop_editor"
    const val IMAGE_ENHANCEMENT = "image_enhancement"
    const val MULTIPAGE_PREVIEW = "multipage_preview"
    const val OCR_RESULTS = "ocr_results/{docId}"
    const val PDF_VIEWER = "pdf_viewer/{docId}"
    const val PDF_EDITOR = "pdf_editor/{docId}"
    const val FOLDER_MANAGER = "folder_manager"
    const val SEARCH = "search"
    const val CLOUD_STORAGE = "cloud_storage"
    const val SUBSCRIPTION_PLANS = "subscription_plans"
    const val SETTINGS = "settings"
    const val PRIVACY_SECURITY = "privacy_security"

    fun ocrResults(docId: String) = "ocr_results/$docId"
    fun pdfViewer(docId: String) = "pdf_viewer/$docId"
    fun pdfEditor(docId: String) = "pdf_editor/$docId"
}

private enum class BottomNavTab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    HOME(Routes.HOME, "Home", Icons.Filled.Home),
    DOCUMENTS(Routes.DOCUMENTS, "Documents", Icons.Filled.FolderCopy),
    AI_TOOLS(Routes.AI_TOOLS, "AI Tools", Icons.Filled.AutoAwesome),
    PDF_TOOLS(Routes.PDF_TOOLS, "Tools", Icons.Filled.Build),
    PROFILE(Routes.PROFILE, "Profile", Icons.Filled.Person)
}

@Composable
fun ScanProApp() {
    val context = LocalContext.current
    val appContext = context.applicationContext
    val prefsManager = remember { PreferencesManager(appContext) }
    val preferences by prefsManager.preferencesFlow.collectAsStateWithLifecycle(initialValue = UserPreferences())
    val currentUser by Firebase.auth.authStateFlow().collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)

    val scope = rememberCoroutineScope()
    var showSplash by remember { mutableStateOf(true) }

    ScanProTheme(themeMode = preferences.themeMode) {
        when {
            showSplash -> {
                SplashScreen(onFinished = { showSplash = false })
            }

            !preferences.onboardingCompleted -> {
                OnboardingScreen(
                    onFinish = {
                        scope.launch { prefsManager.setOnboardingCompleted(true) }
                    }
                )
            }

            currentUser == null && !preferences.guestModeEnabled -> {
                AuthScreen(
                    onAuthSuccess = {},
                    onContinueAsGuest = {
                        scope.launch { prefsManager.setGuestMode(true) }
                    }
                )
            }

            else -> {
                val uid = currentUser?.uid
                val isGuest = uid == null
                key(uid ?: "guest") {
                    WorkspaceShell(
                        uid = uid,
                        isGuest = isGuest,
                        appContext = appContext,
                        preferences = preferences,
                        prefsManager = prefsManager,
                        onRequestSignIn = {
                            scope.launch { prefsManager.setGuestMode(false) }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun WorkspaceShell(
    uid: String?,
    isGuest: Boolean,
    appContext: Context,
    preferences: UserPreferences,
    prefsManager: PreferencesManager,
    onRequestSignIn: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    var unlockedThisSession by rememberSaveable(uid ?: "guest") { mutableStateOf(false) }
    val biometricAvailable = remember { BiometricLockHelper.isBiometricAvailable(context) }
    val needsLock = preferences.appLockEnabled &&
        !unlockedThisSession &&
        (preferences.pinHash.isNotBlank() || (preferences.biometricEnabled && biometricAvailable))

    if (needsLock) {
        LaunchedEffect(Unit) {
            if (preferences.biometricEnabled && biometricAvailable) {
                val activity = context.findActivity() as? FragmentActivity
                if (activity != null) {
                    BiometricLockHelper.showBiometricPrompt(
                        activity = activity,
                        onSuccess = { unlockedThisSession = true },
                        onError = {}
                    )
                }
            }
        }
        AppLockScreen(
            biometricAvailable = biometricAvailable,
            biometricEnabled = preferences.biometricEnabled,
            hasPin = preferences.pinHash.isNotBlank(),
            onVerifyPin = { pin -> prefsManager.verifyPin(pin, preferences.pinHash) },
            onBiometricRequest = {
                val activity = context.findActivity() as? FragmentActivity
                if (activity != null) {
                    BiometricLockHelper.showBiometricPrompt(
                        activity = activity,
                        onSuccess = { unlockedThisSession = true },
                        onError = {}
                    )
                }
            },
            onUnlocked = { unlockedThisSession = true }
        )
        return
    }

    val pdfEngine = remember { PdfToolkitEngine(appContext) }
    val ocrEngine = remember { OcrEngine(appContext) }
    val aiRepository = remember { AiAssistantRepository() }
    val localGuestStore = remember { LocalGuestStore(appContext) }
    val scanRepository = remember(uid) {
        if (uid != null) {
            val db = FirebaseFirestore.getInstance(appContext.getString(R.string.firestore_database_id))
            ScanRepository(db = db)
        } else {
            null
        }
    }
    val vmKeySuffix = uid ?: "guest"

    val workspaceViewModel: WorkspaceViewModel = viewModel(
        key = "workspace_$vmKeySuffix",
        factory = viewModelFactory {
            initializer {
                WorkspaceViewModel(
                    repository = scanRepository,
                    localGuestStore = localGuestStore,
                    pdfEngine = pdfEngine,
                    ocrEngine = ocrEngine,
                    currentUserId = uid
                )
            }
        }
    )

    val scannerViewModel: ScannerViewModel = viewModel(
        key = "scanner_$vmKeySuffix",
        factory = viewModelFactory {
            initializer { ScannerViewModel() }
        }
    )

    val aiViewModel: AiAssistantViewModel = viewModel(
        key = "ai_$vmKeySuffix",
        factory = viewModelFactory {
            initializer {
                AiAssistantViewModel(
                    aiRepository = aiRepository,
                    scanRepository = scanRepository,
                    localGuestStore = localGuestStore,
                    pdfEngine = pdfEngine
                )
            }
        }
    )

    val pdfToolkitViewModel: PdfToolkitViewModel = viewModel(
        key = "pdftoolkit_$vmKeySuffix",
        factory = viewModelFactory {
            initializer {
                PdfToolkitViewModel(
                    pdfEngine = pdfEngine,
                    ocrEngine = ocrEngine
                )
            }
        }
    )

    val userProfile by workspaceViewModel.userProfile.collectAsStateWithLifecycle()
    val documentsState by workspaceViewModel.documentsState.collectAsStateWithLifecycle()
    val foldersState by workspaceViewModel.foldersState.collectAsStateWithLifecycle()
    val aiSessions by workspaceViewModel.aiSessions.collectAsStateWithLifecycle()
    val sharedLinks by workspaceViewModel.sharedLinks.collectAsStateWithLifecycle()
    val isBusy by workspaceViewModel.isBusy.collectAsStateWithLifecycle()
    val statusBanner by workspaceViewModel.statusBanner.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusBanner) {
        val msg = statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            workspaceViewModel.clearBanner()
        }
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.HOME

    var pendingAiDocId by remember { mutableStateOf<String?>(null) }
    var pendingPdfTool by remember { mutableStateOf<PdfToolType?>(null) }
    var homeActionDoc by remember { mutableStateOf<ScanDocument?>(null) }

    val allDocs = (documentsState as? UiState.Success)?.data ?: emptyList()
    val folders = (foldersState as? UiState.Success)?.data ?: emptyList()
    val defaultFilter = remember(preferences.defaultFilter) {
        EnhancementFilter.entries.firstOrNull { it.name == preferences.defaultFilter }
            ?: EnhancementFilter.AUTO_ENHANCE
    }

    val topLevelRoutes = remember { BottomNavTab.entries.map { it.route }.toSet() }
    val showTopLevelNav = currentRoute in topLevelRoutes

    fun navigateTopTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showTopLevelNav && !useRail) {
                    NavigationBar {
                        BottomNavTab.entries.forEach { tab ->
                            NavigationBarItem(
                                selected = currentRoute == tab.route,
                                onClick = { navigateTopTab(tab.route) },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("nav_tab_${tab.name}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showTopLevelNav && useRail) {
                    NavigationRail {
                        BottomNavTab.entries.forEach { tab ->
                            NavigationRailItem(
                                selected = currentRoute == tab.route,
                                onClick = { navigateTopTab(tab.route) },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("rail_tab_${tab.name}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = Routes.HOME
                    ) {
                        composable(Routes.HOME) {
                            HomeDashboardScreen(
                                userProfile = userProfile,
                                isGuest = isGuest,
                                documentsState = documentsState,
                                foldersState = foldersState,
                                isBusy = isBusy,
                                onSignInClick = onRequestSignIn,
                                onScanClick = {
                                    scannerViewModel.clearSession()
                                    navController.navigate(Routes.SCANNER_CAMERA)
                                },
                                onImportGallery = { uris ->
                                    workspaceViewModel.importImagesFromUris(
                                        context = context,
                                        uris = uris,
                                        title = "Imported Scan ${System.currentTimeMillis() % 1000}"
                                    ) { newId ->
                                        navController.navigate(Routes.pdfViewer(newId))
                                    }
                                },
                                onImportPdf = { uri, name ->
                                    workspaceViewModel.importPdfFromUri(uri, name) { newId ->
                                        navController.navigate(Routes.pdfViewer(newId))
                                    }
                                },
                                onOpenSearch = { navController.navigate(Routes.SEARCH) },
                                onOpenAiAssistant = {
                                    pendingAiDocId = null
                                    navigateTopTab(Routes.AI_TOOLS)
                                },
                                onOpenDocument = { doc -> navController.navigate(Routes.pdfViewer(doc.id)) },
                                onToggleFavorite = { doc -> workspaceViewModel.toggleFavorite(doc) },
                                onOpenDocumentActions = { doc -> homeActionDoc = doc },
                                onOpenFolders = { navController.navigate(Routes.FOLDER_MANAGER) },
                                onOpenPdfTool = { tool ->
                                    pendingPdfTool = tool
                                    navigateTopTab(Routes.PDF_TOOLS)
                                },
                                onOpenCloudStorage = { navController.navigate(Routes.CLOUD_STORAGE) },
                                onOpenSubscription = { navController.navigate(Routes.SUBSCRIPTION_PLANS) },
                                onOpenProfile = { navigateTopTab(Routes.PROFILE) },
                                onOpenDocumentsTab = { navigateTopTab(Routes.DOCUMENTS) }
                            )
                        }

                        composable(Routes.DOCUMENTS) {
                            DocumentLibraryScreen(
                                documentsState = documentsState,
                                foldersState = foldersState,
                                workspaceViewModel = workspaceViewModel,
                                pdfEngine = pdfEngine,
                                onScanClick = {
                                    scannerViewModel.clearSession()
                                    navController.navigate(Routes.SCANNER_CAMERA)
                                },
                                onOpenDocument = { doc -> navController.navigate(Routes.pdfViewer(doc.id)) },
                                onOpenOcr = { doc -> navController.navigate(Routes.ocrResults(doc.id)) },
                                onOpenAi = { doc ->
                                    pendingAiDocId = doc.id
                                    navigateTopTab(Routes.AI_TOOLS)
                                },
                                onOpenFolders = { navController.navigate(Routes.FOLDER_MANAGER) },
                                onOpenSearch = { navController.navigate(Routes.SEARCH) }
                            )
                        }

                        composable(Routes.AI_TOOLS) {
                            AiAssistantScreen(
                                documentsState = documentsState,
                                initialDocumentId = pendingAiDocId,
                                aiSessions = aiSessions,
                                aiViewModel = aiViewModel,
                                onScanNow = {
                                    scannerViewModel.clearSession()
                                    navController.navigate(Routes.SCANNER_CAMERA)
                                }
                            )
                        }

                        composable(Routes.PDF_TOOLS) {
                            PdfToolsScreen(
                                documentsState = documentsState,
                                initialTool = pendingPdfTool,
                                onClearInitialTool = { pendingPdfTool = null },
                                pdfToolkitViewModel = pdfToolkitViewModel,
                                workspaceViewModel = workspaceViewModel,
                                onOpenPdfEditor = { doc -> navController.navigate(Routes.pdfEditor(doc.id)) }
                            )
                        }

                        composable(Routes.PROFILE) {
                            ProfileScreen(
                                userProfile = userProfile,
                                isGuest = isGuest,
                                documentsCount = allDocs.count { !it.trashed },
                                onSignInClick = onRequestSignIn,
                                onOpenCloudStorage = { navController.navigate(Routes.CLOUD_STORAGE) },
                                onOpenSubscription = { navController.navigate(Routes.SUBSCRIPTION_PLANS) },
                                onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                                onOpenPrivacy = { navController.navigate(Routes.PRIVACY_SECURITY) },
                                onSignOut = {
                                    scope.launch { prefsManager.setGuestMode(false) }
                                    signOut(credentialManager = credentialManager, scope = scope)
                                }
                            )
                        }

                        composable(Routes.SCANNER_CAMERA) {
                            ScannerCameraScreen(
                                scannerViewModel = scannerViewModel,
                                defaultFilter = defaultFilter,
                                autoCaptureDefault = preferences.autoCaptureEnabled,
                                onBack = { navController.popBackStack() },
                                onOpenCrop = { navController.navigate(Routes.CROP_EDITOR) },
                                onOpenMultiPagePreview = { navController.navigate(Routes.MULTIPAGE_PREVIEW) }
                            )
                        }

                        composable(Routes.CROP_EDITOR) {
                            CropEditorScreen(
                                scannerViewModel = scannerViewModel,
                                onBack = { navController.popBackStack() },
                                onNextEnhance = { navController.navigate(Routes.IMAGE_ENHANCEMENT) }
                            )
                        }

                        composable(Routes.IMAGE_ENHANCEMENT) {
                            ImageEnhancementScreen(
                                scannerViewModel = scannerViewModel,
                                onBack = { navController.popBackStack() },
                                onDone = {
                                    navController.navigate(Routes.MULTIPAGE_PREVIEW) {
                                        popUpTo(Routes.SCANNER_CAMERA)
                                    }
                                }
                            )
                        }

                        composable(Routes.MULTIPAGE_PREVIEW) {
                            val drafts by scannerViewModel.pages.collectAsStateWithLifecycle()
                            MultiPagePreviewScreen(
                                scannerViewModel = scannerViewModel,
                                folders = folders,
                                isSaving = isBusy,
                                onBack = { navController.popBackStack() },
                                onAddPageCamera = { navController.popBackStack(Routes.SCANNER_CAMERA, inclusive = false) },
                                onEditCrop = { idx ->
                                    scannerViewModel.selectPage(idx)
                                    navController.navigate(Routes.CROP_EDITOR)
                                },
                                onEditEnhance = { idx ->
                                    scannerViewModel.selectPage(idx)
                                    navController.navigate(Routes.IMAGE_ENHANCEMENT)
                                },
                                onSaveDocument = { title, folderId, runAutoOcr ->
                                    workspaceViewModel.saveScannerPagesAsDocument(
                                        title = title,
                                        folderId = folderId,
                                        drafts = drafts,
                                        runAutoOcr = runAutoOcr
                                    ) { savedId ->
                                        scannerViewModel.clearSession()
                                        navController.navigate(Routes.pdfViewer(savedId)) {
                                            popUpTo(Routes.HOME)
                                        }
                                    }
                                }
                            )
                        }

                        composable(
                            route = Routes.OCR_RESULTS,
                            arguments = listOf(navArgument("docId") { type = NavType.StringType })
                        ) { entry ->
                            val docId = entry.arguments?.getString("docId") ?: ""
                            val doc = allDocs.firstOrNull { it.id == docId }
                            if (doc != null) {
                                OcrResultsScreen(
                                    doc = doc,
                                    workspaceViewModel = workspaceViewModel,
                                    aiViewModel = aiViewModel,
                                    ocrEngine = ocrEngine,
                                    pdfEngine = pdfEngine,
                                    onBack = { navController.popBackStack() },
                                    onOpenAi = {
                                        pendingAiDocId = doc.id
                                        navigateTopTab(Routes.AI_TOOLS)
                                    }
                                )
                            } else {
                                LaunchedEffect(Unit) { navController.popBackStack() }
                            }
                        }

                        composable(
                            route = Routes.PDF_VIEWER,
                            arguments = listOf(navArgument("docId") { type = NavType.StringType })
                        ) { entry ->
                            val docId = entry.arguments?.getString("docId") ?: ""
                            val doc = allDocs.firstOrNull { it.id == docId }
                            if (doc != null) {
                                PdfViewerScreen(
                                    doc = doc,
                                    pdfEngine = pdfEngine,
                                    onBack = { navController.popBackStack() },
                                    onEditPdf = { navController.navigate(Routes.pdfEditor(doc.id)) },
                                    onOpenOcr = { navController.navigate(Routes.ocrResults(doc.id)) },
                                    onOpenAi = {
                                        pendingAiDocId = doc.id
                                        navigateTopTab(Routes.AI_TOOLS)
                                    }
                                )
                            } else {
                                LaunchedEffect(Unit) { navController.popBackStack() }
                            }
                        }

                        composable(
                            route = Routes.PDF_EDITOR,
                            arguments = listOf(navArgument("docId") { type = NavType.StringType })
                        ) { entry ->
                            val docId = entry.arguments?.getString("docId") ?: ""
                            val doc = allDocs.firstOrNull { it.id == docId }
                            if (doc != null) {
                                PdfEditorScreen(
                                    doc = doc,
                                    pdfEngine = pdfEngine,
                                    workspaceViewModel = workspaceViewModel,
                                    onBack = { navController.popBackStack() }
                                )
                            } else {
                                LaunchedEffect(Unit) { navController.popBackStack() }
                            }
                        }

                        composable(Routes.FOLDER_MANAGER) {
                            FolderManagerScreen(
                                foldersState = foldersState,
                                documentsState = documentsState,
                                workspaceViewModel = workspaceViewModel,
                                onBack = { navController.popBackStack() },
                                onOpenDocument = { doc -> navController.navigate(Routes.pdfViewer(doc.id)) }
                            )
                        }

                        composable(Routes.SEARCH) {
                            SearchScreen(
                                documentsState = documentsState,
                                onBack = { navController.popBackStack() },
                                onOpenDocument = { doc -> navController.navigate(Routes.pdfViewer(doc.id)) }
                            )
                        }

                        composable(Routes.CLOUD_STORAGE) {
                            CloudStorageScreen(
                                userProfile = userProfile,
                                isGuest = isGuest,
                                documentsState = documentsState,
                                sharedLinks = sharedLinks,
                                workspaceViewModel = workspaceViewModel,
                                onBack = { navController.popBackStack() },
                                onSignInClick = onRequestSignIn,
                                onOpenSubscription = { navController.navigate(Routes.SUBSCRIPTION_PLANS) }
                            )
                        }

                        composable(Routes.SUBSCRIPTION_PLANS) {
                            SubscriptionPlansScreen(
                                currentPlanTier = userProfile?.planTier ?: "FREE",
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(Routes.SETTINGS) {
                            SettingsScreen(
                                preferences = preferences,
                                preferencesManager = prefsManager,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(Routes.PRIVACY_SECURITY) {
                            PrivacySecurityScreen(
                                isGuest = isGuest,
                                preferences = preferences,
                                preferencesManager = prefsManager,
                                workspaceViewModel = workspaceViewModel,
                                pdfEngine = pdfEngine,
                                onBack = { navController.popBackStack() },
                                onAccountDeleted = {
                                    if (isGuest) {
                                        navController.popBackStack(Routes.HOME, inclusive = false)
                                    } else {
                                        scope.launch { prefsManager.setGuestMode(false) }
                                        signOut(credentialManager = credentialManager, scope = scope)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (homeActionDoc != null) {
        DocumentActionSheet(
            doc = homeActionDoc!!,
            folders = folders,
            workspaceViewModel = workspaceViewModel,
            pdfEngine = pdfEngine,
            onDismiss = { homeActionDoc = null },
            onOpenOcr = {
                val target = homeActionDoc!!
                homeActionDoc = null
                navController.navigate(Routes.ocrResults(target.id))
            },
            onOpenAi = {
                val target = homeActionDoc!!
                homeActionDoc = null
                pendingAiDocId = target.id
                navigateTopTab(Routes.AI_TOOLS)
            }
        )
    }
}

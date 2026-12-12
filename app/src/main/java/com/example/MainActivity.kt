package com.example

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.core.di.ScanForgeContainer
import com.example.core.firebase.configureAppCheck
import com.example.core.security.SecuritySettings
import com.example.feature.camera.CameraScanScreen
import com.example.feature.camera.CameraScanViewModel
import com.example.feature.cloud.CloudAuthGate
import com.example.feature.cloud.CloudWorkspaceScreen
import com.example.feature.cloud.CloudWorkspaceViewModel
import com.example.feature.editor.CropScreen
import com.example.feature.editor.CropViewModel
import com.example.feature.editor.EnhanceScreen
import com.example.feature.editor.EnhanceViewModel
import com.example.feature.library.VaultScreen
import com.example.feature.library.VaultViewModel
import com.example.feature.markup.MarkupScreen
import com.example.feature.markup.MarkupViewModel
import com.example.feature.ocr.OcrScreen
import com.example.feature.ocr.OcrViewModel
import com.example.feature.security.AppLockGateOverlay
import com.example.feature.security.SecurityScreen
import com.example.feature.tools.AiLabMode
import com.example.feature.tools.AiLabScreen
import com.example.feature.tools.CountCamScreen
import com.example.feature.tools.IdPhotoMakerScreen
import com.example.feature.tools.QrStudioScreen
import com.example.feature.tools.SmartCaptureMode
import com.example.feature.tools.SmartCaptureModesScreen
import com.example.feature.tools.ToolsHubScreen
import com.example.feature.viewer.ViewerScreen
import com.example.feature.viewer.ViewerViewModel
import com.example.navigation.ScanForgeRoute
import com.example.ui.theme.ScanForgeTheme

private enum class HomeTab(val label: String, val icon: ImageVector) {
    VAULT("Vault", Icons.Filled.Description),
    TOOLS("Tools", Icons.Filled.Build),
    CLOUD("Cloud", Icons.Filled.CloudSync),
    SECURITY("Security", Icons.Filled.Security)
}

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Configure Firebase App Check with launch intent before UI or ViewModels
        configureAppCheck(this, intent)

        enableEdgeToEdge()

        setContent {
            val container = remember { ScanForgeContainer(applicationContext) }
            val securitySettings by container.appLockManager.settingsFlow
                .collectAsStateWithLifecycle(initialValue = null)
            var isUnlocked by rememberSaveable { mutableStateOf(false) }

            // Auto-clear lock only once DataStore emits and confirms lock is disabled
            LaunchedEffect(securitySettings?.appLockEnabled) {
                if (securitySettings?.appLockEnabled == false) {
                    isUnlocked = true
                }
            }

            ScanForgeTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    val currentSettings = securitySettings
                    when {
                        currentSettings == null -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(com.example.ui.theme.ObsidianBg)
                            )
                        }
                        currentSettings.appLockEnabled && !isUnlocked -> {
                            AppLockGateOverlay(
                                appLockManager = container.appLockManager,
                                settings = currentSettings,
                                onUnlocked = { isUnlocked = true }
                            )
                        }
                        else -> {
                            ScanForgeAppNav(
                                container = container,
                                appContext = applicationContext,
                                onLockNow = { isUnlocked = false }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScanForgeAppNav(
    container: ScanForgeContainer,
    appContext: android.content.Context,
    onLockNow: () -> Unit
) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = ScanForgeRoute.Vault
    ) {
        composable<ScanForgeRoute.Vault> {
            MainHubScaffold(
                container = container,
                appContext = appContext,
                onOpenCamera = { navController.navigate(ScanForgeRoute.Camera) },
                onNavigateToCrop = { navController.navigate(ScanForgeRoute.Crop) },
                onNavigateToEnhance = { navController.navigate(ScanForgeRoute.Enhance) },
                onOpenDocument = { docId -> navController.navigate(ScanForgeRoute.Viewer(docId)) },
                onOpenCaptureMode = { mode -> navController.navigate(ScanForgeRoute.SmartCapture(mode.name)) },
                onOpenIdPhotoMaker = { navController.navigate(ScanForgeRoute.IdPhotoMaker) },
                onOpenCountCam = { navController.navigate(ScanForgeRoute.CountCam) },
                onOpenQrStudio = { navController.navigate(ScanForgeRoute.QrStudio()) },
                onOpenAiLab = { mode -> navController.navigate(ScanForgeRoute.AiLab(mode.name)) },
                onLockNow = onLockNow
            )
        }

        composable<ScanForgeRoute.Camera> {
            val vm: CameraScanViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        CameraScanViewModel(
                            repository = container.documentRepository,
                            sessionStore = container.scanSessionStore
                        )
                    }
                }
            )
            CameraScanScreen(
                viewModel = vm,
                onClose = { navController.popBackStack() },
                onNavigateToCrop = { navController.navigate(ScanForgeRoute.Crop) },
                onNavigateToEnhance = {
                    val popped = navController.popBackStack(
                        route = ScanForgeRoute.Enhance,
                        inclusive = false
                    )
                    if (!popped) {
                        navController.navigate(ScanForgeRoute.Enhance)
                    }
                }
            )
        }

        composable<ScanForgeRoute.Crop> {
            val vm: CropViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        CropViewModel(
                            repository = container.documentRepository,
                            sessionStore = container.scanSessionStore
                        )
                    }
                }
            )
            CropScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() },
                onCropApplied = {
                    val popped = navController.popBackStack(
                        route = ScanForgeRoute.Enhance,
                        inclusive = false
                    )
                    if (!popped) {
                        navController.navigate(ScanForgeRoute.Enhance) {
                            popUpTo(ScanForgeRoute.Crop) { inclusive = true }
                        }
                    }
                }
            )
        }

        composable<ScanForgeRoute.Enhance> {
            val vm: EnhanceViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        EnhanceViewModel(
                            repository = container.documentRepository,
                            sessionStore = container.scanSessionStore
                        )
                    }
                }
            )
            EnhanceScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() },
                onOpenCrop = { navController.navigate(ScanForgeRoute.Crop) },
                onAddMorePages = { navController.navigate(ScanForgeRoute.Camera) },
                onSavedToVault = { docId ->
                    navController.navigate(ScanForgeRoute.Viewer(docId)) {
                        popUpTo(ScanForgeRoute.Vault) { inclusive = false }
                    }
                }
            )
        }

        composable<ScanForgeRoute.Viewer> { backStackEntry ->
            val route = backStackEntry.toRoute<ScanForgeRoute.Viewer>()
            val vm: ViewerViewModel = viewModel(
                key = "viewer_${route.documentId}",
                factory = viewModelFactory {
                    initializer {
                        ViewerViewModel(
                            documentId = route.documentId,
                            context = appContext,
                            repository = container.documentRepository,
                            pdfEngine = container.pdfEngine
                        )
                    }
                }
            )
            ViewerScreen(
                viewModel = vm,
                onBack = {
                    navController.popBackStack(route = ScanForgeRoute.Vault, inclusive = false)
                },
                onOpenMarkup = { docId, pageId ->
                    navController.navigate(ScanForgeRoute.Markup(docId, pageId))
                },
                onOpenOcr = { docId, pageId ->
                    navController.navigate(ScanForgeRoute.Ocr(docId, pageId))
                },
                onOpenAiLab = { imagePath, _, pageId ->
                    navController.navigate(
                        ScanForgeRoute.AiLab(
                            modeName = AiLabMode.CLEANUP.name,
                            initialImagePath = imagePath,
                            sourcePageId = pageId
                        )
                    )
                },
                onGenerateQr = { payload ->
                    navController.navigate(ScanForgeRoute.QrStudio(prefillPayload = payload))
                },
                onOpenExtractedDocument = { newDocId ->
                    navController.navigate(ScanForgeRoute.Viewer(newDocId))
                }
            )
        }

        composable<ScanForgeRoute.Markup> { backStackEntry ->
            val route = backStackEntry.toRoute<ScanForgeRoute.Markup>()
            val vm: MarkupViewModel = viewModel(
                key = "markup_${route.documentId}_${route.pageId}",
                factory = viewModelFactory {
                    initializer {
                        MarkupViewModel(
                            documentId = route.documentId,
                            pageId = route.pageId,
                            repository = container.documentRepository
                        )
                    }
                }
            )
            MarkupScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() }
            )
        }

        composable<ScanForgeRoute.Ocr> { backStackEntry ->
            val route = backStackEntry.toRoute<ScanForgeRoute.Ocr>()
            val vm: OcrViewModel = viewModel(
                key = "ocr_${route.documentId}_${route.pageId}",
                factory = viewModelFactory {
                    initializer {
                        OcrViewModel(
                            documentId = route.documentId,
                            pageId = route.pageId,
                            context = appContext,
                            repository = container.documentRepository,
                            aiRepository = container.geminiAiRepository
                        )
                    }
                }
            )
            OcrScreen(
                viewModel = vm,
                onBack = { navController.popBackStack() }
            )
        }

        composable<ScanForgeRoute.SmartCapture> { backStackEntry ->
            val route = backStackEntry.toRoute<ScanForgeRoute.SmartCapture>()
            val mode = runCatching { SmartCaptureMode.valueOf(route.modeName) }
                .getOrDefault(SmartCaptureMode.BOOK_SPLIT)
            SmartCaptureModesScreen(
                mode = mode,
                repository = container.documentRepository,
                onBack = { navController.popBackStack() },
                onSavedToVault = { docId ->
                    navController.navigate(ScanForgeRoute.Viewer(docId)) {
                        popUpTo(ScanForgeRoute.Vault) { inclusive = false }
                    }
                }
            )
        }

        composable<ScanForgeRoute.IdPhotoMaker> {
            IdPhotoMakerScreen(
                repository = container.documentRepository,
                onBack = { navController.popBackStack() },
                onSavedToVault = { docId ->
                    navController.navigate(ScanForgeRoute.Viewer(docId)) {
                        popUpTo(ScanForgeRoute.Vault) { inclusive = false }
                    }
                }
            )
        }

        composable<ScanForgeRoute.CountCam> {
            CountCamScreen(
                aiRepository = container.geminiAiRepository,
                onBack = { navController.popBackStack() }
            )
        }

        composable<ScanForgeRoute.QrStudio> { backStackEntry ->
            val route = backStackEntry.toRoute<ScanForgeRoute.QrStudio>()
            QrStudioScreen(
                prefillPayload = route.prefillPayload,
                onBack = { navController.popBackStack() }
            )
        }

        composable<ScanForgeRoute.AiLab> { backStackEntry ->
            val route = backStackEntry.toRoute<ScanForgeRoute.AiLab>()
            val mode = runCatching { AiLabMode.valueOf(route.modeName) }.getOrDefault(AiLabMode.CLEANUP)
            AiLabScreen(
                mode = mode,
                initialImagePath = route.initialImagePath.takeIf { it.isNotBlank() },
                sourcePageId = route.sourcePageId.takeIf { it > 0L },
                repository = container.documentRepository,
                aiRepository = container.geminiAiRepository,
                onBack = { navController.popBackStack() },
                onSavedToVault = { docId ->
                    navController.navigate(ScanForgeRoute.Viewer(docId)) {
                        popUpTo(ScanForgeRoute.Vault) { inclusive = false }
                    }
                }
            )
        }
    }
}

@Composable
private fun MainHubScaffold(
    container: ScanForgeContainer,
    appContext: android.content.Context,
    onOpenCamera: () -> Unit,
    onNavigateToCrop: () -> Unit,
    onNavigateToEnhance: () -> Unit,
    onOpenDocument: (Long) -> Unit,
    onOpenCaptureMode: (SmartCaptureMode) -> Unit,
    onOpenIdPhotoMaker: () -> Unit,
    onOpenCountCam: () -> Unit,
    onOpenQrStudio: () -> Unit,
    onOpenAiLab: (AiLabMode) -> Unit,
    onLockNow: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 840.dp

        if (useRail) {
            Row(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
                NavigationRail {
                    HomeTab.entries.forEachIndexed { idx, tab ->
                        NavigationRailItem(
                            selected = selectedTab == idx,
                            onClick = { selectedTab = idx },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                            modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                        )
                    }
                }
                HubTabContent(
                    selectedTab = selectedTab,
                    container = container,
                    appContext = appContext,
                    onOpenCamera = onOpenCamera,
                    onNavigateToCrop = onNavigateToCrop,
                    onNavigateToEnhance = onNavigateToEnhance,
                    onOpenDocument = onOpenDocument,
                    onOpenCaptureMode = onOpenCaptureMode,
                    onOpenIdPhotoMaker = onOpenIdPhotoMaker,
                    onOpenCountCam = onOpenCountCam,
                    onOpenQrStudio = onOpenQrStudio,
                    onOpenAiLab = onOpenAiLab,
                    onLockNow = onLockNow,
                    modifier = Modifier.weight(1f).fillMaxSize()
                )
            }
        } else {
            Scaffold(
                contentWindowInsets = WindowInsets.navigationBars,
                bottomBar = {
                    NavigationBar {
                        HomeTab.entries.forEachIndexed { idx, tab ->
                            NavigationBarItem(
                                selected = selectedTab == idx,
                                onClick = { selectedTab = idx },
                                icon = { Icon(tab.icon, contentDescription = tab.label) },
                                label = { Text(tab.label) },
                                modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(innerPadding)
                ) {
                    HubTabContent(
                        selectedTab = selectedTab,
                        container = container,
                        appContext = appContext,
                        onOpenCamera = onOpenCamera,
                        onNavigateToCrop = onNavigateToCrop,
                        onNavigateToEnhance = onNavigateToEnhance,
                        onOpenDocument = onOpenDocument,
                        onOpenCaptureMode = onOpenCaptureMode,
                        onOpenIdPhotoMaker = onOpenIdPhotoMaker,
                        onOpenCountCam = onOpenCountCam,
                        onOpenQrStudio = onOpenQrStudio,
                        onOpenAiLab = onOpenAiLab,
                        onLockNow = onLockNow,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun HubTabContent(
    selectedTab: Int,
    container: ScanForgeContainer,
    appContext: android.content.Context,
    onOpenCamera: () -> Unit,
    onNavigateToCrop: () -> Unit,
    onNavigateToEnhance: () -> Unit,
    onOpenDocument: (Long) -> Unit,
    onOpenCaptureMode: (SmartCaptureMode) -> Unit,
    onOpenIdPhotoMaker: () -> Unit,
    onOpenCountCam: () -> Unit,
    onOpenQrStudio: () -> Unit,
    onOpenAiLab: (AiLabMode) -> Unit,
    onLockNow: () -> Unit,
    modifier: Modifier = Modifier
) {
    when (HomeTab.entries[selectedTab]) {
        HomeTab.VAULT -> {
            val vm: VaultViewModel = viewModel(
                factory = viewModelFactory {
                    initializer {
                        VaultViewModel(
                            repository = container.documentRepository,
                            sessionStore = container.scanSessionStore
                        )
                    }
                }
            )
            VaultScreen(
                viewModel = vm,
                onOpenCamera = onOpenCamera,
                onNavigateToCrop = onNavigateToCrop,
                onNavigateToEnhance = onNavigateToEnhance,
                onOpenDocument = onOpenDocument,
                modifier = modifier
            )
        }

        HomeTab.TOOLS -> {
            ToolsHubScreen(
                onOpenCaptureMode = onOpenCaptureMode,
                onOpenIdPhotoMaker = onOpenIdPhotoMaker,
                onOpenCountCam = onOpenCountCam,
                onOpenQrStudio = onOpenQrStudio,
                onOpenAiLab = onOpenAiLab,
                modifier = modifier
            )
        }

        HomeTab.CLOUD -> {
            Box(modifier = modifier) {
                CloudAuthGate { uid, email, displayName ->
                    val vm: CloudWorkspaceViewModel = viewModel(
                        key = uid,
                        factory = viewModelFactory {
                            initializer {
                                CloudWorkspaceViewModel(
                                    currentUserId = uid,
                                    context = appContext,
                                    documentRepository = container.documentRepository,
                                    cloudRepository = container.cloudSyncRepository
                                )
                            }
                        }
                    )
                    CloudWorkspaceScreen(
                        userEmail = email,
                        userName = displayName,
                        viewModel = vm
                    )
                }
            }
        }

        HomeTab.SECURITY -> {
            SecurityScreen(
                appLockManager = container.appLockManager,
                onLockNow = onLockNow,
                modifier = modifier
            )
        }
    }
}

package com.jarvis.remote.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.google.firebase.auth.FirebaseAuth
import com.jarvis.remote.R
import com.jarvis.remote.ai.GeminiAiService
import com.jarvis.remote.data.JarvisRepository
import com.jarvis.remote.data.cloud.attemptAutoSignIn
import com.jarvis.remote.data.cloud.authStateFlow
import com.jarvis.remote.data.cloud.onGoogleSignInClicked
import com.jarvis.remote.data.cloud.signOutGoogle
import com.jarvis.remote.data.local.JarvisPreferences
import com.jarvis.remote.data.local.LocalImageStore
import com.jarvis.remote.data.model.StorageMode
import com.jarvis.remote.ui.chat.ChatScreen
import com.jarvis.remote.ui.chat.ChatViewModel
import com.jarvis.remote.ui.components.RioErrorBanner
import com.jarvis.remote.ui.components.RioGlassCard
import com.jarvis.remote.ui.components.RioStatusDot
import com.jarvis.remote.ui.decide.DecideScreen
import com.jarvis.remote.ui.remote.RemoteScreen
import com.jarvis.remote.ui.studio.StudioScreen
import com.jarvis.remote.ui.theme.RioBorder
import com.jarvis.remote.ui.theme.RioBorderAccent
import com.jarvis.remote.ui.theme.RioCyan
import com.jarvis.remote.ui.theme.RioEmerald
import com.jarvis.remote.ui.theme.RioNavy
import com.jarvis.remote.ui.theme.RioPanel
import com.jarvis.remote.ui.theme.RioTextSecondary
import com.jarvis.remote.ui.theme.RioViolet
import com.jarvis.remote.ui.theme.RioVioletContainer
import com.jarvis.remote.ui.theme.RioVoid
import com.jarvis.remote.ui.voice.VoiceScreen
import com.jarvis.remote.ui.workspaces.StudioVoiceDecideViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
data object ChatRoute

@Serializable
data object StudioRoute

@Serializable
data object VoiceRoute

@Serializable
data object DecideRoute

@Serializable
data object RemoteRoute

private data class NavDestinationItem(
    val label: String,
    val icon: ImageVector,
    val route: Any,
    val tag: String
)

private val NAV_ITEMS = listOf(
    NavDestinationItem("Chat", Icons.Rounded.ChatBubbleOutline, ChatRoute, "nav_chat"),
    NavDestinationItem("Studio", Icons.Rounded.Palette, StudioRoute, "nav_studio"),
    NavDestinationItem("Voice", Icons.Rounded.GraphicEq, VoiceRoute, "nav_voice"),
    NavDestinationItem("Decide", Icons.Rounded.Gavel, DecideRoute, "nav_decide"),
    NavDestinationItem("Remote", Icons.Rounded.DesktopWindows, RemoteRoute, "nav_remote")
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JarvisApp(
    repository: JarvisRepository,
    aiService: GeminiAiService,
    preferences: JarvisPreferences,
    imageStore: LocalImageStore
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember { CredentialManager.create(context) }

    val currentUser by remember { FirebaseAuth.getInstance().authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = FirebaseAuth.getInstance().currentUser)
    val preferredStorageMode by preferences.storageMode
        .collectAsStateWithLifecycle(initialValue = StorageMode.LOCAL)
    val ttsEnabled by preferences.ttsEnabled
        .collectAsStateWithLifecycle(initialValue = true)

    var showAccountSheet by remember { mutableStateOf(false) }
    var isSigningIn by remember { mutableStateOf(false) }
    var authError by remember { mutableStateOf<String?>(null) }

    // Attempt silent Google sign-in once if user previously enabled Cloud mode.
    LaunchedEffect(Unit) {
        val savedMode = preferences.storageMode.first()
        if (savedMode == StorageMode.CLOUD && FirebaseAuth.getInstance().currentUser == null) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                onAuthSuccess = { authError = null },
                onUnauthenticated = { /* User remains safely in Local mode until signing in */ },
                scope = scope
            )
        }
    }

    // Strict auth gate: Cloud Firestore queries only run when authenticated.
    val effectiveMode = if (preferredStorageMode == StorageMode.CLOUD && currentUser != null) {
        StorageMode.CLOUD
    } else {
        StorageMode.LOCAL
    }
    val sessionKey = "${effectiveMode.name}_${currentUser?.uid ?: "local"}"

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    val navigateTo: (Any) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    key(sessionKey) {
        val chatViewModel: ChatViewModel = viewModel(
            key = "chat_$sessionKey",
            factory = ChatViewModel.provideFactory(
                repository = repository,
                aiService = aiService,
                storageMode = effectiveMode,
                userId = currentUser?.uid
            )
        )
        val workspaceViewModel: StudioVoiceDecideViewModel = viewModel(
            key = "workspace_$sessionKey",
            factory = StudioVoiceDecideViewModel.provideFactory(
                repository = repository,
                aiService = aiService,
                imageStore = imageStore,
                storageMode = effectiveMode,
                userId = currentUser?.uid
            )
        )
        val syncMessage by workspaceViewModel.syncMessage.collectAsStateWithLifecycle()

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(RioVoid)
        ) {
            val useRail = maxWidth >= 600.dp

            val contentNavHost: @Composable (Modifier) -> Unit = { mod ->
                NavHost(
                    navController = navController,
                    startDestination = ChatRoute,
                    modifier = mod
                ) {
                    composable<ChatRoute> {
                        ChatScreen(viewModel = chatViewModel)
                    }
                    composable<StudioRoute> {
                        StudioScreen(viewModel = workspaceViewModel)
                    }
                    composable<VoiceRoute> {
                        VoiceScreen(
                            viewModel = workspaceViewModel,
                            ttsEnabled = ttsEnabled
                        )
                    }
                    composable<DecideRoute> {
                        DecideScreen(viewModel = workspaceViewModel)
                    }
                    composable<RemoteRoute> {
                        RemoteScreen()
                    }
                }
            }

            if (useRail) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    NavigationRail(
                        containerColor = RioNavy,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(modifier = Modifier.height(8.dp))
                        NAV_ITEMS.forEach { item ->
                            val selected = currentDestination?.hasRoute(item.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(item.route) },
                                icon = { Icon(item.icon, contentDescription = item.label) },
                                label = { Text(item.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = RioViolet,
                                    selectedTextColor = RioViolet,
                                    indicatorColor = RioVioletContainer,
                                    unselectedIconColor = RioTextSecondary,
                                    unselectedTextColor = RioTextSecondary
                                ),
                                modifier = Modifier.testTag(item.tag)
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        RioCommandTopBar(
                            effectiveMode = effectiveMode,
                            userDisplayName = currentUser?.displayName ?: currentUser?.email,
                            onAccountClick = { showAccountSheet = true },
                            modifier = Modifier.widthIn(max = 960.dp)
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .widthIn(max = 960.dp)
                                .fillMaxWidth()
                        ) {
                            contentNavHost(Modifier.fillMaxSize())
                        }
                    }
                }
            } else {
                Scaffold(
                    containerColor = RioVoid,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    topBar = {
                        RioCommandTopBar(
                            effectiveMode = effectiveMode,
                            userDisplayName = currentUser?.displayName ?: currentUser?.email,
                            onAccountClick = { showAccountSheet = true },
                            modifier = Modifier.statusBarsPadding()
                        )
                    },
                    bottomBar = {
                        NavigationBar(
                            containerColor = RioNavy,
                            modifier = Modifier.navigationBarsPadding()
                        ) {
                            NAV_ITEMS.forEach { item ->
                                val selected = currentDestination?.hasRoute(item.route::class) == true
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTo(item.route) },
                                    icon = { Icon(item.icon, contentDescription = item.label) },
                                    label = { Text(item.label, maxLines = 1) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = RioViolet,
                                        selectedTextColor = RioViolet,
                                        indicatorColor = RioVioletContainer,
                                        unselectedIconColor = RioTextSecondary,
                                        unselectedTextColor = RioTextSecondary
                                    ),
                                    modifier = Modifier.testTag(item.tag)
                                )
                            }
                        }
                    }
                ) { innerPadding ->
                    contentNavHost(
                        Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                    )
                }
            }
        }

        if (showAccountSheet) {
            ModalBottomSheet(
                onDismissRequest = {
                    showAccountSheet = false
                    workspaceViewModel.clearSyncMessage()
                },
                containerColor = RioPanel
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Storage, Sync & Voice",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )

                    authError?.let { err ->
                        RioErrorBanner(message = err, onDismiss = { authError = null })
                    }

                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = effectiveMode == StorageMode.LOCAL,
                            onClick = {
                                scope.launch { preferences.setStorageMode(StorageMode.LOCAL) }
                            },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            icon = { Icon(Icons.Rounded.Smartphone, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("storage_mode_local_button")
                        ) {
                            Text("Local Device")
                        }
                        SegmentedButton(
                            selected = effectiveMode == StorageMode.CLOUD,
                            onClick = {
                                if (currentUser != null) {
                                    scope.launch { preferences.setStorageMode(StorageMode.CLOUD) }
                                } else {
                                    isSigningIn = true
                                    authError = null
                                    onGoogleSignInClicked(
                                        context = context,
                                        credentialManager = credentialManager,
                                        onAuthSuccess = {
                                            isSigningIn = false
                                            scope.launch { preferences.setStorageMode(StorageMode.CLOUD) }
                                        },
                                        onAuthError = { msg ->
                                            isSigningIn = false
                                            authError = msg
                                        },
                                        onAuthCancelled = { isSigningIn = false },
                                        scope = scope
                                    )
                                }
                            },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            icon = { Icon(Icons.Rounded.CloudDone, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            modifier = Modifier.testTag("storage_mode_cloud_button")
                        ) {
                            Text("Cloud Sync")
                        }
                    }

                    RioGlassCard(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (currentUser == null) {
                                Text(
                                    text = "Cloud Sync (Google Account)",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Local mode works completely offline. Sign in with Google to sync threads, documents, voice logs, and rubric verdicts across devices via Firestore.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = {
                                        isSigningIn = true
                                        authError = null
                                        onGoogleSignInClicked(
                                            context = context,
                                            credentialManager = credentialManager,
                                            onAuthSuccess = {
                                                isSigningIn = false
                                                scope.launch { preferences.setStorageMode(StorageMode.CLOUD) }
                                            },
                                            onAuthError = { msg ->
                                                isSigningIn = false
                                                authError = msg
                                            },
                                            onAuthCancelled = { isSigningIn = false },
                                            scope = scope
                                        )
                                    },
                                    enabled = !isSigningIn,
                                    colors = ButtonDefaults.buttonColors(containerColor = RioViolet),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("google_sign_in_button")
                                ) {
                                    if (isSigningIn) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Signing in...")
                                    } else {
                                        Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Sign in with Google")
                                    }
                                }
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    RioStatusDot(color = RioEmerald)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = currentUser?.displayName ?: "Signed in",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = currentUser?.email ?: currentUser?.uid.orEmpty(),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = RioCyan
                                        )
                                    }
                                }

                                Button(
                                    onClick = { workspaceViewModel.syncLocalRecordsToCloud() },
                                    colors = ButtonDefaults.buttonColors(containerColor = RioViolet),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("sync_local_to_cloud_button")
                                ) {
                                    Icon(Icons.Rounded.CloudSync, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Sync Local Records to Cloud")
                                }

                                syncMessage?.let { msg ->
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = RioCyan
                                    )
                                }

                                OutlinedButton(
                                    onClick = {
                                        signOutGoogle(
                                            credentialManager = credentialManager,
                                            scope = scope,
                                            onSignOutComplete = {
                                                scope.launch { preferences.setStorageMode(StorageMode.LOCAL) }
                                            }
                                        )
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("google_sign_out_button")
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Sign out & Return to Local")
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = RioBorder)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Spoken Voice Replies (TTS)",
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = "Automatically read Voice Chat and Translation outputs aloud.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = ttsEnabled,
                            onCheckedChange = { enabled ->
                                scope.launch { preferences.setTtsEnabled(enabled) }
                            },
                            modifier = Modifier.testTag("settings_tts_switch")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RioCommandTopBar(
    effectiveMode: StorageMode,
    userDisplayName: String?,
    onAccountClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = RioNavy,
        border = BorderStroke(0.5.dp, RioBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_jarvis_emblem_1796490630547),
                    contentDescription = "JARVIS RIO emblem",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                )
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "JARVIS",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(RioVioletContainer)
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "RIO",
                                style = MaterialTheme.typography.labelSmall,
                                color = RioCyan,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    Text(
                        text = userDisplayName ?: "Standalone Neural Command",
                        style = MaterialTheme.typography.labelSmall,
                        color = RioTextSecondary
                    )
                }
            }

            Surface(
                onClick = onAccountClick,
                shape = RoundedCornerShape(12.dp),
                color = RioPanel,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (effectiveMode == StorageMode.CLOUD) RioBorderAccent else RioBorder
                ),
                modifier = Modifier.testTag("account_storage_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    RioStatusDot(
                        color = if (effectiveMode == StorageMode.CLOUD) RioEmerald else RioCyan
                    )
                    Icon(
                        imageVector = if (effectiveMode == StorageMode.CLOUD) {
                            Icons.Rounded.CloudDone
                        } else {
                            Icons.Rounded.AutoAwesome
                        },
                        contentDescription = "Storage and account settings",
                        tint = if (effectiveMode == StorageMode.CLOUD) RioViolet else RioCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (effectiveMode == StorageMode.CLOUD) "Cloud" else "Local",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

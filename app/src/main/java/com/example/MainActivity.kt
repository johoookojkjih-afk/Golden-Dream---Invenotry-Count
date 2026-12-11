package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.notifications.WeeklyStockReminderManager
import com.example.ui.auth.AuthScreen
import com.example.ui.inventory.StockSyncHome
import com.example.ui.theme.HighContrastPreferences
import com.example.ui.theme.StockSyncTheme
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class MainActivity : ComponentActivity() {
    private var requestedDestinationName by mutableStateOf<String?>(null)
    private var requestedDestinationNonce by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WeeklyStockReminderManager.ensureScheduledIfEnabled(applicationContext)
        consumeDeepLinkIntent(intent)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        setContent {
            val initialHighContrast = HighContrastPreferences.load(LocalContext.current)
            StockSyncTheme(highContrastMode = initialHighContrast) {
                AppNavigation(
                    requestedDestinationName = requestedDestinationName,
                    requestedDestinationNonce = requestedDestinationNonce,
                    onConsumeRequestedDestination = { requestedDestinationName = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        consumeDeepLinkIntent(intent)
    }

    private fun consumeDeepLinkIntent(intent: Intent?) {
        val rawTarget = intent?.getStringExtra(WeeklyStockReminderManager.EXTRA_START_DESTINATION)
            ?: if (intent?.action == WeeklyStockReminderManager.ACTION_OPEN_STOCK_COUNT) {
                WeeklyStockReminderManager.DESTINATION_STOCK_COUNT
            } else {
                null
            }
        val target = rawTarget?.takeIf { it in ALLOWED_DEEP_LINK_DESTINATIONS }
        if (target != null) {
            requestedDestinationName = target
            requestedDestinationNonce += 1
        }
    }

    companion object {
        private val ALLOWED_DEEP_LINK_DESTINATIONS = setOf(
            WeeklyStockReminderManager.DESTINATION_STOCK_COUNT,
        )
    }
}

private fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth ->
        trySend(auth.currentUser)
    }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

@Composable
fun AppNavigation(
    auth: FirebaseAuth? = null,
    requestedDestinationName: String? = null,
    requestedDestinationNonce: Int = 0,
    onConsumeRequestedDestination: () -> Unit = {},
) {
    val context = LocalContext.current
    val resolvedAuth = remember(auth, context) {
        auth ?: if (FirebaseApp.getApps(context).isNotEmpty()) {
            runCatching { Firebase.auth }.getOrNull()
        } else {
            null
        }
    }

    if (resolvedAuth == null) {
        Scaffold { innerPadding ->
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                color = MaterialTheme.colorScheme.background,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Application Configuration Incomplete",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        text = "Required backend configuration is unavailable in this build. Please reinstall the verified release or contact your workspace administrator.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        }
        return
    }

    val currentUser by resolvedAuth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = resolvedAuth.currentUser)

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            StockSyncHome(
                currentUserId = user.uid,
                requestedDestinationName = requestedDestinationName,
                requestedDestinationNonce = requestedDestinationNonce,
                onConsumeRequestedDestination = onConsumeRequestedDestination,
            )
        }
    }
}

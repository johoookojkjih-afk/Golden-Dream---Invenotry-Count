package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.notifications.WeeklyStockReminderManager
import com.example.ui.auth.AuthScreen
import com.example.ui.inventory.StockSyncHome
import com.example.ui.theme.StockSyncTheme
import com.google.firebase.Firebase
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
            StockSyncTheme {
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
        val target = intent?.getStringExtra(WeeklyStockReminderManager.EXTRA_START_DESTINATION)
            ?: if (intent?.action == WeeklyStockReminderManager.ACTION_OPEN_STOCK_COUNT) {
                WeeklyStockReminderManager.DESTINATION_STOCK_COUNT
            } else {
                null
            }
        if (!target.isNullOrBlank()) {
            requestedDestinationName = target
            requestedDestinationNonce += 1
        }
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
    auth: FirebaseAuth = Firebase.auth,
    requestedDestinationName: String? = null,
    requestedDestinationNonce: Int = 0,
    onConsumeRequestedDestination: () -> Unit = {},
) {
    val currentUser by auth.authStateFlow()
        .collectAsStateWithLifecycle(initialValue = auth.currentUser)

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

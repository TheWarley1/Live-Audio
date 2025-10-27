package com.example.liveaudio

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.core.content.ContextCompat
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.liveaudio.ui.screens.*
import com.example.liveaudio.ui.theme.LiveAudioTheme



class MainActivity : ComponentActivity() {

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allGranted = permissions.entries.all { it.value }
        if (allGranted) {
            Toast.makeText(
                this,
                "Microphone permission granted",
                Toast.LENGTH_SHORT
            ).show()
            Log.d("MainActivity", "All permissions granted")
        } else {
            Toast.makeText(
                this,
                "Microphone permission is required to record audio",
                Toast.LENGTH_LONG
            ).show()
            Log.e("MainActivity", "Microphone permission denied")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        requestPermissions()

        setContent {
            LiveAudioTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    MainScreen()
                }
            }
        }
    }

    private fun requestPermissions() {
        val permissions = arrayOf(
            Manifest.permission.RECORD_AUDIO
        )

        val permissionsToRequest = permissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }

        if (permissionsToRequest.isNotEmpty()) {
            requestPermissionLauncher.launch(permissionsToRequest.toTypedArray())
        } else {
            // Permission already granted - log it
            Log.d("MainActivity", "Microphone permission already granted")
        }
    }
}

@Composable
fun MainScreen() {
    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    Scaffold(
        bottomBar = {
            NavigationBar(
                containerColor = Color(0xFF1A1F2E)
            ) {
                NavigationBarItem(
                    icon = {
                        Icon(
                            Icons.Default.Mic,
                            "Live",
                            tint = if (currentRoute == "live") Color(0xFF00BCD4) else Color.White.copy(alpha = 0.6f)
                        )
                    },
                    label = {
                        Text(
                            "Live",
                            color = if (currentRoute == "live") Color(0xFF00BCD4) else Color.White.copy(alpha = 0.6f)
                        )
                    },
                    selected = currentRoute == "live",
                    onClick = { navController.navigate("live") {
                        popUpTo("live") { inclusive = true }
                    }},
                    colors = NavigationBarItemDefaults.colors(
                        indicatorColor = Color(0xFF252B3A)
                    )
                )
                NavigationBarItem(
                    icon = {
                        Icon(
                            Icons.Default.Upload,
                            "Upload",
                            tint = if (currentRoute == "upload") Color(0xFF00BCD4) else Color.White.copy(alpha = 0.6f)
                        )
                    },
                    label = {
                        Text(
                            "Upload",
                            color = if (currentRoute == "upload") Color(0xFF00BCD4) else Color.White.copy(alpha = 0.6f)
                        )
                    },
                    selected = currentRoute == "upload",
                    onClick = { navController.navigate("upload") {
                        popUpTo("live")
                    }},
                    colors = NavigationBarItemDefaults.colors(
                        indicatorColor = Color(0xFF252B3A)
                    )
                )
                NavigationBarItem(
                    icon = {
                        Icon(
                            Icons.Default.History,
                            "History",
                            tint = if (currentRoute == "history") Color(0xFF00BCD4) else Color.White.copy(alpha = 0.6f)
                        )
                    },
                    label = {
                        Text(
                            "History",
                            color = if (currentRoute == "history") Color(0xFF00BCD4) else Color.White.copy(alpha = 0.6f)
                        )
                    },
                    selected = currentRoute == "history",
                    onClick = { navController.navigate("history") {
                        popUpTo("live")
                    }},
                    colors = NavigationBarItemDefaults.colors(
                        indicatorColor = Color(0xFF252B3A)
                    )
                )
                NavigationBarItem(
                    icon = {
                        Icon(
                            Icons.Default.Settings,
                            "Settings",
                            tint = if (currentRoute == "settings") Color(0xFF00BCD4) else Color.White.copy(alpha = 0.6f)
                        )
                    },
                    label = {
                        Text(
                            "Settings",
                            color = if (currentRoute == "settings") Color(0xFF00BCD4) else Color.White.copy(alpha = 0.6f)
                        )
                    },
                    selected = currentRoute == "settings",
                    onClick = { navController.navigate("settings") {
                        popUpTo("live")
                    }},
                    colors = NavigationBarItemDefaults.colors(
                        indicatorColor = Color(0xFF252B3A)
                    )
                )
            }
        }
    ) { paddingValues ->
        NavHost(
            navController = navController,
            startDestination = "live",
            modifier = Modifier.padding(paddingValues)
        ) {
            composable("live") { LiveAudioScreen() }
            composable("upload") { UploadScreen() }
            composable("history") { HistoryScreen() }
            composable("settings") { SettingsScreen() }
        }
    }
}
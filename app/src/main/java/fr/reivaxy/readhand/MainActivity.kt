package fr.reivaxy.readhand

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

private val Ink = Color(0xFF0C1424)
private val Mint = Color(0xFF71F0C0)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Mint, background = Ink)) {
                HandReaderScreen()
            }
        }
    }
}

@Composable
private fun HandReaderScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val view = LocalView.current
    fun hasPermission() = ContextCompat.checkSelfPermission(
        context, Manifest.permission.CAMERA
    ) == PackageManager.PERMISSION_GRANTED
    var permitted by remember { mutableStateOf(hasPermission()) }
    var requested by rememberSaveable { mutableStateOf(false) }
    var lens by rememberSaveable { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var attempt by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf(DetectionState()) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { permitted = it; requested = true }

    DisposableEffect(lifecycleOwner, view) {
        val previousKeepScreenOn = view.keepScreenOn
        view.keepScreenOn = true
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permitted = hasPermission()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            view.keepScreenOn = previousKeepScreenOn
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    Column(
        Modifier.fillMaxSize().background(Ink).safeDrawingPadding().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("ReadHand", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("Your fingers. Counted live.", color = Color(0xFFA7B5CB))
            }
            Surface(color = Mint.copy(alpha = 0.12f), shape = RoundedCornerShape(50)) {
                Text("ON DEVICE", Modifier.padding(12.dp, 8.dp), color = Mint, fontSize = 11.sp)
            }
        }
        Surface(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            shape = RoundedCornerShape(28.dp), color = Color(0xFF182338)
        ) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (permitted) {
                    key(lens, attempt) { CameraPreview(lens) { state = it } }
                    Surface(
                        modifier = Modifier.align(Alignment.TopStart).padding(16.dp),
                        color = Ink.copy(alpha = 0.8f), shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            when {
                                state.error != null -> "CAMERA PAUSED"
                                !state.ready -> "STARTING…"
                                state.count != null -> "● HAND DETECTED"
                                else -> "LOOKING FOR A HAND"
                            },
                            Modifier.padding(12.dp, 8.dp), color = Mint, fontSize = 11.sp
                        )
                    }
                    if (state.error != null) {
                        Column(
                            Modifier.background(Ink.copy(alpha = 0.9f)).padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(state.error.orEmpty(), color = Color.White)
                            Button(onClick = { state = DetectionState(); attempt++ }) { Text("Retry") }
                        }
                    }
                } else {
                    Column(
                        Modifier.padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        Text("Let’s see your hand", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Text("Allow camera access to count raised fingers. Images stay on your phone.")
                        Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                            Text("Allow camera")
                        }
                        if (requested) {
                            TextButton(onClick = {
                                context.startActivity(Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.parse("package:${context.packageName}")
                                ))
                            }) { Text("Open permission settings") }
                        }
                    }
                }
            }
        }
        Surface(shape = RoundedCornerShape(24.dp), color = Color(0xFF182338)) {
            Row(
                Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Text(
                    if (permitted && state.error == null) state.count?.toString() ?: "—" else "—",
                    color = Mint, fontSize = 64.sp, fontWeight = FontWeight.Bold
                )
                Column {
                    Text(if (state.count == 1) "finger raised" else "fingers raised",
                        fontWeight = FontWeight.SemiBold, fontSize = 20.sp)
                    Text(
                        if (permitted && state.count != null && state.error == null) "Updates as you move"
                        else "Show one hand to the camera", color = Color(0xFFA7B5CB)
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Keep your whole hand in view\nin good lighting.",
                Modifier.weight(1f), color = Color(0xFFA7B5CB), fontSize = 12.sp)
            OutlinedButton(enabled = permitted, onClick = {
                state = DetectionState()
                lens = if (lens == CameraSelector.LENS_FACING_BACK)
                    CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
            }) { Text("Flip camera") }
        }
    }
}

@Composable
private fun CameraPreview(lens: Int, onState: (DetectionState) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val callback by rememberUpdatedState(onState)
    val preview = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    AndroidView(factory = { preview }, modifier = Modifier.fillMaxSize())
    DisposableEffect(preview, owner, lens) {
        val session = HandCameraSession(context, owner, preview, lens) { callback(it) }
        session.start()
        onDispose { session.close() }
    }
}